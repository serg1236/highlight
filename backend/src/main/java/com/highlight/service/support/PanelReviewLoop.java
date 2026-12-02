package com.highlight.service.support;

import com.highlight.ai.ClaudeStructuredCaller.CaptionedImage;
import com.highlight.ai.ExtractionResponse;
import com.highlight.ai.GeneratedImage;
import com.highlight.ai.ImageGenerationClient.SourceImage;
import com.highlight.ai.PanelReview;
import com.highlight.ai.PanelReviewClient;
import com.highlight.ai.PanelReviewInput;
import com.highlight.ai.TokenUsage;
import com.highlight.config.ComicProperties;
import com.highlight.entity.AttemptAction;
import com.highlight.entity.ComicPanelAttempt;
import com.highlight.repository.BookRepository;
import com.highlight.repository.ComicPanelAttemptRepository;
import com.highlight.repository.ComicRepository;
import com.highlight.service.support.ComicPrompts.PanelInput;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The check-and-repair loop of one panel image ({@code highlight.comic.review}). Each drawing is reviewed against the
 * panel's checklist, its faces are compared close-up ({@link FaceChecker}), and it is scored by its failed checks
 * ({@link PanelReview#score()}); a drawing with no critical failure and at least {@code acceptScore} is kept. Otherwise
 * the next attempt edits the drawing when the review names one fix, or draws the panel again told the faults, until
 * {@code maxAttempts} drawings or the comic's {@code maxImageCostPerComic}. The best drawing is kept: one without a
 * critical failure beats one with, then the smaller penalty wins. A review that fails ends the loop with the drawings
 * so far, so a panel never fails because of its review; a drawing that fails after the first one ends it too.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PanelReviewLoop {

	/**
	 * Bonus that ranks any drawing without a critical failure above every drawing with one.
	 */
	private static final int NO_CRITICAL_BONUS = 1000;

	private final PanelReviewClient reviewClient;

	private final FaceChecker faceChecker;

	private final ComicPanelAttemptRepository attemptRepository;

	private final ComicRepository comicRepository;

	private final BookRepository bookRepository;

	private final CostCalculator costCalculator;

	private final ComicProperties properties;

	/**
	 * Draws a panel image: one image call with its prompt and references, frame check included.
	 */
	@FunctionalInterface
	public interface PanelDrawer {

		GeneratedImage draw(String prompt, List<SourceImage> references);
	}

	/**
	 * @param prompt     the panel's prompt
	 * @param references the panel's reference images, numbered from 1 in {@code input}
	 * @param target     identifiers of the image for the logs
	 */
	public record Request(Long imageId, Long comicId, Long bookId, String style, PanelInput input, String prompt,
						  List<SourceImage> references, ComicProperties.ImageModel model, String target) {
	}

	/**
	 * The kept drawing, with the tokens of every drawing made for it.
	 *
	 * @param reviewScore the kept drawing's score; null when it was not reviewed
	 */
	public record Drawn(GeneratedImage image, Integer reviewScore, int attempts) {
	}

	public Drawn draw(Request request, PanelDrawer drawer) {
		var settings = properties.review();
		var checklist = ComicPrompts.checklist(request.input());
		var captions = ComicPrompts.referenceCaptions(request.input());
		var action = AttemptAction.GENERATE;
		var drawing = drawer.draw(request.prompt(), request.references());
		long inputTokens = 0;
		long outputTokens = 0;
		Candidate best = null;
		var attempt = 0;
		while (true) {
			attempt++;
			inputTokens += drawing.inputTokens();
			outputTokens += drawing.outputTokens();
			var review = review(request, drawing, checklist, captions);
			saveAttempt(request, attempt, action, drawing, review);
			var candidate = new Candidate(drawing, review.map(Reviewed::review).orElse(null));
			if (best == null || candidate.rank() > best.rank()) {
				best = candidate;
			}
			if (review.isEmpty() || accepted(review.get().review(), settings.acceptScore())
				|| attempt >= settings.maxAttempts() || overBudget(request, inputTokens, outputTokens)) {
				logOutcome(request, attempt, best, review.isPresent());
				break;
			}
			var verdict = review.get().review();
			try {
				if (isBlank(verdict.repair())) {
					action = AttemptAction.REDRAW;
					drawing = drawer.draw(ComicPrompts.withFixes(request.prompt(), faults(verdict)),
							request.references());
				} else {
					action = AttemptAction.EDIT;
					var sources = new ArrayList<SourceImage>();
					sources.add(new SourceImage(drawing.bytes(), drawing.mimeType()));
					sources.addAll(request.references());
					drawing = drawer.draw(ComicPrompts.repair(request.style(), verdict.repair()), sources);
				}
			} catch (RuntimeException e) {
				log.warn("Panel attempt failed; keeping the best drawing so far: {}, attempt={}, action={}",
						request.target(), attempt + 1, action, e);
				break;
			}
		}
		var kept = best.drawing();
		return new Drawn(new GeneratedImage(kept.bytes(), kept.mimeType(), inputTokens, outputTokens),
				best.review() == null ? null : best.review().score(), attempt);
	}

	/**
	 * Reviews the drawing and records the review's cost on the comic and the book; empty when the review fails.
	 */
	private Optional<Reviewed> review(Request request, GeneratedImage drawing,
									  List<PanelReviewInput.ChecklistItem> checklist, List<String> captions) {
		try {
			var references = new ArrayList<CaptionedImage>();
			for (var i = 0; i < request.references().size(); i++) {
				var reference = request.references().get(i);
				var caption = i < captions.size() ? captions.get(i) : "Image " + (i + 2) + ": a reference image.";
				references.add(new CaptionedImage(caption, reference.bytes(), reference.mimeType()));
			}
			var input = new PanelReviewInput(new CaptionedImage("Image 1: the panel to review.", drawing.bytes(),
					drawing.mimeType()), references, checklist);
			ExtractionResponse<PanelReview> response = reviewClient.review(input);
			var cost = recordUsage(request, response.usage());
			var faces = faceChecker.check(new SourceImage(drawing.bytes(), drawing.mimeType()), request.references(),
					request.input().figures(), response.result(), request.target());
			for (var usage : faces.usages()) {
				cost = cost.add(recordUsage(request, usage));
			}
			var review = response.result().withFailures(faces.failures());
			log.info("Panel reviewed: {}, score={}, critical={}, {}", request.target(), review.score(),
					review.hasCriticalFailure(), verdict(review));
			return Optional.of(new Reviewed(review, faces.notes(), cost));
		} catch (RuntimeException e) {
			log.warn("Panel review failed; keeping the drawing unreviewed: {}", request.target(), e);
			return Optional.empty();
		}
	}

	/**
	 * Adds one review call to the usage of the comic and the book.
	 *
	 * @return the call's cost
	 */
	private BigDecimal recordUsage(Request request, TokenUsage usage) {
		var cost = costCalculator.cost(usage, properties.review().pricing());
		comicRepository.addUsage(request.comicId(), usage.inputTokens(), usage.outputTokens(), cost, BigDecimal.ZERO);
		bookRepository.addPortraitUsage(request.bookId(), usage.inputTokens(), usage.outputTokens(), cost,
				BigDecimal.ZERO);
		return cost;
	}

	private void saveAttempt(Request request, int attempt, AttemptAction action, GeneratedImage drawing,
							 Optional<Reviewed> review) {
		try {
			attemptRepository.save(ComicPanelAttempt.builder()
					.imageId(request.imageId())
					.attempt(attempt)
					.action(action)
					.score(review.map(reviewed -> reviewed.review().score()).orElse(null))
					.critical(review.map(reviewed -> reviewed.review().hasCriticalFailure()).orElse(null))
					.review(review.map(reviewed -> summary(reviewed)).orElse(null))
					.repair(review.map(reviewed -> blankToNull(reviewed.review().repair())).orElse(null))
					.imageCostUsd(request.model().pricing().cost(drawing.inputTokens(), drawing.outputTokens()))
					.reviewCostUsd(review.map(Reviewed::cost).orElse(BigDecimal.ZERO))
					.build());
		} catch (RuntimeException e) {
			log.error("Could not record panel attempt: {}, attempt={}", request.target(), attempt, e);
		}
	}

	private static boolean accepted(PanelReview review, int acceptScore) {
		return !review.hasCriticalFailure() && review.score() >= acceptScore;
	}

	/**
	 * Whether the comic's recorded image cost plus this image's drawings so far reach the per-comic limit.
	 */
	private boolean overBudget(Request request, long inputTokens, long outputTokens) {
		var limit = properties.review().maxImageCostPerComic();
		if (limit.signum() == 0) {
			return false;
		}
		var recorded = comicRepository.findById(request.comicId())
				.map(comic -> comic.getImageCostUsd()).orElse(BigDecimal.ZERO);
		var spent = recorded.add(request.model().pricing().cost(inputTokens, outputTokens));
		if (spent.compareTo(limit) >= 0) {
			log.warn("Comic image budget reached; no more panel attempts: {}, spentUsd={}, limitUsd={}",
					request.target(), spent, limit);
			return true;
		}
		return false;
	}

	/**
	 * The failed critical and major checks, e.g. "person-A: wears a long coat".
	 */
	private static List<String> faults(PanelReview review) {
		var faults = review.checks().stream()
				.filter(check -> !check.pass() && check.severity() != PanelReview.Severity.MINOR)
				.map(check -> check.id() + ": " + (isBlank(check.note()) ? "not as described" : check.note().strip()))
				.toList();
		return faults.isEmpty() ? List.of("it did not match the description closely enough") : faults;
	}

	/**
	 * What the review asks for, for the log: "verdict=accepted", "verdict=edit, repair=..." or "verdict=redraw,
	 * faults=...". The attempt limit or the budget may still stop the loop before an edit or a redraw.
	 */
	private String verdict(PanelReview review) {
		if (accepted(review, properties.review().acceptScore())) {
			return "verdict=accepted";
		}
		if (!isBlank(review.repair())) {
			return "verdict=edit, repair=" + review.repair().strip();
		}
		return "verdict=redraw, faults=" + String.join("; ", faults(review));
	}

	/**
	 * One line per check, passed ones included, with what the review compared, and one per compared face, so a wrong
	 * verdict can be explained.
	 */
	private static String summary(Reviewed reviewed) {
		var checks = reviewed.review().checks().stream()
				.map(check -> check.id() + ": " + (check.pass() ? "PASS"
						: "FAIL " + check.severity() + (isBlank(check.note()) ? "" : " - " + check.note().strip()))
							  + (isBlank(check.comparison()) ? "" : " [" + check.comparison().strip().replaceAll("\\s+", " ") + "]"));
		return Stream.concat(checks, reviewed.faceNotes().stream()).collect(Collectors.joining("\n"));
	}

	private static void logOutcome(Request request, int attempts, Candidate best, boolean reviewed) {
		log.info("Panel drawing chosen: {}, attempts={}, score={}, critical={}, reviewed={}", request.target(),
				attempts, best.review() == null ? null : best.review().score(),
				best.review() == null ? null : best.review().hasCriticalFailure(), reviewed);
	}

	private static boolean isBlank(String value) {
		return value == null || value.isBlank();
	}

	private static String blankToNull(String value) {
		return isBlank(value) ? null : value.strip();
	}

	private record Reviewed(PanelReview review, List<String> faceNotes, BigDecimal cost) {
	}

	/**
	 * A drawing and its review; null when it was not reviewed, which ranks below any reviewed drawing.
	 */
	private record Candidate(GeneratedImage drawing, PanelReview review) {

		int rank() {
			if (review == null) {
				return Integer.MIN_VALUE;
			}
			return -review.penalty() + (review.hasCriticalFailure() ? 0 : NO_CRITICAL_BONUS);
		}
	}
}
