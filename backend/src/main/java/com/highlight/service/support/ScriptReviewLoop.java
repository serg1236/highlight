package com.highlight.service.support;

import com.highlight.ai.ComicScript;
import com.highlight.ai.ComicScriptClient;
import com.highlight.ai.ComicScriptInput;
import com.highlight.ai.ScriptReview;
import com.highlight.ai.ScriptReviewClient;
import com.highlight.ai.ScriptReviewInput;
import com.highlight.ai.TokenUsage;
import com.highlight.config.AnthropicProperties;
import com.highlight.config.ComicProperties;
import com.highlight.repository.BookRepository;
import com.highlight.repository.ComicRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * The check-and-repair loop of a comic script ({@code highlight.comic.script-review}): the dialog must read as a
 * conversation. A script with issues that break it is written again, told the issues, up to {@code maxRepairs} times;
 * the script with the fewest breaks is kept, and a repair that does not lower them ends the loop. A review or a repair
 * that fails ends it too, with the best script so far, so a comic never fails because of its review.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ScriptReviewLoop {

	private final ScriptReviewClient reviewClient;

	private final ComicScriptClient scriptClient;

	private final ScriptTranscript transcript;

	private final ComicRepository comicRepository;

	private final BookRepository bookRepository;

	private final CostCalculator costCalculator;

	private final ComicProperties properties;

	/**
	 * @param input  what the script was written from
	 * @param script the script as first written
	 */
	public record Request(Long comicId, Long bookId, ComicScriptInput input, ComicScript script) {
	}

	/**
	 * @return the script to draw: the given one or a repaired one
	 */
	public ComicScript improve(Request request) {
		var settings = properties.scriptReview();
		if (!settings.enabled()) {
			return request.script();
		}
		var first = review(request, request.script(), 0);
		if (first.isEmpty()) {
			return request.script();
		}
		var best = new Candidate(request.script(), first.get());
		for (var repair = 1; repair <= settings.maxRepairs() && best.review().breaks() > 0; repair++) {
			var repaired = repair(request, best, repair);
			if (repaired.isEmpty()) {
				break;
			}
			var review = review(request, repaired.get(), repair);
			if (review.isEmpty() || review.get().breaks() >= best.review().breaks()) {
				break;
			}
			best = new Candidate(repaired.get(), review.get());
		}
		log.info("Comic script chosen: comicId={}, repaired={}, breaks={}", request.comicId(),
				best.script() != request.script(), best.review().breaks());
		return best.script();
	}

	private Optional<ScriptReview> review(Request request, ComicScript script, int repair) {
		try {
			var input = request.input();
			var response = reviewClient.review(new ScriptReviewInput(input.request(), input.panelCount(),
					transcript.render(script, input.scene()), input.scene()));
			recordUsage(request, response.usage(), properties.scriptReview().pricing());
			var review = response.result();
			log.info("Comic script reviewed: comicId={}, repair={}, breaks={}, issues={}", request.comicId(), repair,
					review.breaks(), summary(review));
			return Optional.of(review);
		} catch (RuntimeException e) {
			log.warn("Comic script review failed; keeping the best script so far: comicId={}, repair={}",
					request.comicId(), repair, e);
			return Optional.empty();
		}
	}

	private Optional<ComicScript> repair(Request request, Candidate candidate, int repair) {
		try {
			var response = scriptClient.revise(request.input(), candidate.script(), candidate.review().issues());
			recordUsage(request, response.usage(), properties.scriptPricing());
			return Optional.of(response.result());
		} catch (RuntimeException e) {
			log.warn("Comic script repair failed; keeping the best script so far: comicId={}, repair={}",
					request.comicId(), repair, e);
			return Optional.empty();
		}
	}

	private void recordUsage(Request request, TokenUsage usage, AnthropicProperties.Pricing pricing) {
		var cost = costCalculator.cost(usage, pricing);
		comicRepository.addUsage(request.comicId(), usage.inputTokens(), usage.outputTokens(), cost, BigDecimal.ZERO);
		bookRepository.addPortraitUsage(request.bookId(), usage.inputTokens(), usage.outputTokens(), cost,
				BigDecimal.ZERO);
	}

	private static String summary(ScriptReview review) {
		return review.issues().stream()
				.map(issue -> "panel " + issue.panel() + " " + issue.severity() + ": " + issue.problem())
				.collect(Collectors.joining("; ", "[", "]"));
	}

	private record Candidate(ComicScript script, ScriptReview review) {
	}
}
