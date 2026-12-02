package com.highlight.service.support;

import com.highlight.ai.ClaudeStructuredCaller.CaptionedImage;
import com.highlight.ai.ExtractionException;
import com.highlight.ai.ExtractionResponse;
import com.highlight.ai.FaceReview;
import com.highlight.ai.FaceReviewClient;
import com.highlight.ai.GeneratedImage;
import com.highlight.ai.ImageGenerationClient.SourceImage;
import com.highlight.ai.ImageGenerationException;
import com.highlight.ai.PanelReview;
import com.highlight.ai.PanelReview.Check;
import com.highlight.ai.PanelReview.Head;
import com.highlight.ai.PanelReview.Severity;
import com.highlight.ai.PanelReviewClient;
import com.highlight.ai.PanelReviewInput;
import com.highlight.ai.TokenUsage;
import com.highlight.config.AnthropicProperties;
import com.highlight.config.ComicProperties;
import com.highlight.config.ImageProperties;
import com.highlight.entity.AttemptAction;
import com.highlight.entity.CameraFacing;
import com.highlight.entity.Comic;
import com.highlight.entity.ComicPanelAttempt;
import com.highlight.entity.PanelShot;
import com.highlight.repository.BookRepository;
import com.highlight.repository.ComicPanelAttemptRepository;
import com.highlight.repository.ComicRepository;
import com.highlight.service.support.ComicPrompts.Figure;
import com.highlight.service.support.ComicPrompts.PanelInput;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PanelReviewLoopTest {

	private static final Long IMAGE_ID = 500L;

	private static final Long COMIC_ID = 100L;

	private static final Long BOOK_ID = 1L;

	private static final String STYLE = "inked";

	private static final String PROMPT = "draw the panel";

	private static final SourceImage BACKGROUND = new SourceImage("background".getBytes(StandardCharsets.UTF_8),
			"image/png");

	private static final SourceImage PORTRAIT = new SourceImage("portrait".getBytes(StandardCharsets.UTF_8),
			"image/png");

	private static final PanelInput INPUT = new PanelInput(PanelShot.WIDE, "[A] bows", null,
			List.of(new Figure("A", "bows", 2, false, "a tall man", null)), 1, CameraFacing.BACK, null, null, null,
			null, null);

	private static final ComicProperties.ImageModel MODEL = new ComicProperties.ImageModel("gemini-3.1-flash-image",
			new ImageProperties.Pricing(new BigDecimal("0.30"), new BigDecimal("30.00")));

	private static final AnthropicProperties.Pricing REVIEW_PRICING = new AnthropicProperties.Pricing(
			new BigDecimal("2.00"), new BigDecimal("10.00"), 1_000_000, new BigDecimal("2.00"),
			new BigDecimal("10.00"));

	/**
	 * 3000 x 2.00 + 200 x 10.00 per million tokens.
	 */
	private static final BigDecimal REVIEW_COST = new BigDecimal("0.008000");

	/**
	 * 100 x 0.30 + 1000 x 30.00 per million tokens.
	 */
	private static final BigDecimal DRAWING_COST = new BigDecimal("0.030030");

	private static final PanelReviewLoop.Request REQUEST = new PanelReviewLoop.Request(IMAGE_ID, COMIC_ID, BOOK_ID,
			STYLE, INPUT, PROMPT, List.of(BACKGROUND, PORTRAIT), MODEL, "comicId=100, panel=0");

	@Mock
	private PanelReviewClient reviewClient;

	@Mock
	private ComicPanelAttemptRepository attemptRepository;

	@Mock
	private ComicRepository comicRepository;

	@Mock
	private BookRepository bookRepository;

	@Mock
	private FaceReviewClient faceReviewClient;

	private final List<DrawCall> drawCalls = new ArrayList<>();

	@Test
	void draw_acceptedFirstTime_keepsItAndRecordsAttemptAndReviewCost() {
		// given
		var drawing = drawing("first");
		when(reviewClient.review(any(PanelReviewInput.class))).thenReturn(response(passing()));

		// when
		var actual = loop(BigDecimal.ZERO).draw(REQUEST, drawer(drawing));

		// then
		assertDrawn(drawing, 100, 1000, 100, 1, actual);
		assertEquals(List.of(new DrawCall(PROMPT, List.of(BACKGROUND, PORTRAIT))), drawCalls);
		var input = ArgumentCaptor.forClass(PanelReviewInput.class);
		verify(reviewClient).review(input.capture());
		assertEquals(new PanelReviewInput(new CaptionedImage("Image 1: the panel to review.", drawing.bytes(),
				"image/jpeg"), List.of(
				new CaptionedImage("Image 2: the empty location of the scene, facing its back wall.",
						BACKGROUND.bytes(), "image/png"),
				new CaptionedImage("Image 3: the reference portrait of person A.", PORTRAIT.bytes(), "image/png")),
				ComicPrompts.checklist(INPUT)), input.getValue());
		var attempt = savedAttempts().getFirst();
		assertEquals(List.of(IMAGE_ID, 1, AttemptAction.GENERATE, 100, false, "people: PASS\nperson-A-face: PASS [both: thin face]"
						+ "\nperson-A-face close-up: SKIPPED - no usable head in the panel",
				DRAWING_COST, REVIEW_COST), List.of(attempt.getImageId(), attempt.getAttempt(), attempt.getAction(),
				attempt.getScore(), attempt.getCritical(), attempt.getReview(), attempt.getImageCostUsd(),
				attempt.getReviewCostUsd()));
		assertNull(attempt.getRepair());
		verify(comicRepository).addUsage(COMIC_ID, 3000, 200, REVIEW_COST, BigDecimal.ZERO);
		verify(bookRepository).addPortraitUsage(BOOK_ID, 3000, 200, REVIEW_COST, BigDecimal.ZERO);
	}

	@Test
	void draw_reviewNamesRepair_editsDrawingWithItFirst() {
		// given
		var first = drawing("first");
		var second = drawing("second");
		when(reviewClient.review(any(PanelReviewInput.class))).thenReturn(
				response(failing("Replace the coat with a nightshirt", Severity.CRITICAL)),
				response(failing("", Severity.MINOR)));

		// when
		var actual = loop(BigDecimal.ZERO).draw(REQUEST, drawer(first, second));

		// then
		assertDrawn(second, 200, 2000, 95, 2, actual);
		assertEquals(new DrawCall(ComicPrompts.repair(STYLE, "Replace the coat with a nightshirt"),
				List.of(new SourceImage(first.bytes(), "image/jpeg"), BACKGROUND, PORTRAIT)), drawCalls.get(1));
		assertEquals(List.of(AttemptAction.GENERATE, AttemptAction.EDIT),
				savedAttempts().stream().map(ComicPanelAttempt::getAction).toList());
		assertEquals("Replace the coat with a nightshirt", savedAttempts().getFirst().getRepair());
	}

	@Test
	void draw_reviewWithoutRepair_redrawsToldTheCriticalAndMajorFaults() {
		// given
		var first = drawing("first");
		var second = drawing("second");
		var review = new PanelReview(List.of(new Check("person-A-face", " image 3: young;\npanel: old ",
				false, Severity.CRITICAL, "another man"), new Check("person-A-outfit", "", false, Severity.MAJOR, " "),
				new Check("room", " ", false, Severity.MINOR, "no stool")), List.of(), " ");
		when(reviewClient.review(any(PanelReviewInput.class))).thenReturn(response(review), response(passing()));

		// when
		var actual = loop(BigDecimal.ZERO).draw(REQUEST, drawer(first, second));

		// then
		assertDrawn(second, 200, 2000, 100, 2, actual);
		assertEquals(new DrawCall(ComicPrompts.withFixes(PROMPT, List.of("person-A-face: another man",
				"person-A-outfit: not as described")), List.of(BACKGROUND, PORTRAIT)), drawCalls.get(1));
		assertEquals("person-A-face: FAIL CRITICAL - another man [image 3: young; panel: old]\nperson-A-outfit: FAIL MAJOR\n"
					 + "room: FAIL MINOR - no stool\nperson-A-face close-up: SKIPPED - no usable head in the panel",
				savedAttempts().getFirst().getReview());
	}

	@Test
	void draw_neverAccepted_keepsDrawingWithoutCriticalFailureOverHigherScore() {
		// given
		var first = drawing("first");
		var second = drawing("second");
		var third = drawing("third");
		when(reviewClient.review(any(PanelReviewInput.class))).thenReturn(
				response(failing("", Severity.CRITICAL)),
				response(failing("", Severity.MAJOR, Severity.MAJOR, Severity.MAJOR)),
				response(failing("", Severity.CRITICAL)));

		// when
		var actual = loop(BigDecimal.ZERO).draw(REQUEST, drawer(first, second, third));

		// then
		assertDrawn(second, 300, 3000, 25, 3, actual);
		assertEquals(3, drawCalls.size());
	}

	@Test
	void draw_everyDrawingScoresZero_keepsTheOneWithTheSmallestPenalty() {
		// given
		var first = drawing("first");
		var second = drawing("second");
		var third = drawing("third");
		when(reviewClient.review(any(PanelReviewInput.class))).thenReturn(
				response(failing("", Severity.CRITICAL, Severity.CRITICAL, Severity.CRITICAL)),
				response(failing("", Severity.CRITICAL, Severity.CRITICAL)),
				response(failing("", Severity.CRITICAL, Severity.CRITICAL, Severity.MAJOR)));

		// when
		var actual = loop(BigDecimal.ZERO).draw(REQUEST, drawer(first, second, third));

		// then
		assertDrawn(second, 300, 3000, 0, 3, actual);
	}

	@ParameterizedTest
	@MethodSource("acceptance")
	void draw_acceptScore80_acceptsUpToFourMinorFailures(List<Severity> failures, int expectedDrawings) {
		// given
		when(reviewClient.review(any(PanelReviewInput.class)))
				.thenReturn(response(failing("", failures.toArray(Severity[]::new))), response(passing()));

		// when
		loop(BigDecimal.ZERO).draw(REQUEST, drawer(drawing("first"), drawing("second")));

		// then
		assertEquals(expectedDrawings, drawCalls.size());
	}

	static Stream<Arguments> acceptance() {
		return Stream.of(
				Arguments.of(Collections.nCopies(4, Severity.MINOR), 1),
				Arguments.of(Collections.nCopies(5, Severity.MINOR), 2),
				Arguments.of(List.of(Severity.MAJOR), 2),
				Arguments.of(List.of(Severity.CRITICAL), 2));
	}

	@Test
	void draw_laterReviewFails_keepsReviewedDrawingEvenWithPenaltyAboveHundred() {
		// given
		var first = drawing("first");
		when(reviewClient.review(any(PanelReviewInput.class)))
				.thenReturn(response(failing("", Severity.CRITICAL, Severity.CRITICAL, Severity.CRITICAL)))
				.thenThrow(new ExtractionException("refused"));

		// when
		var actual = loop(BigDecimal.ZERO).draw(REQUEST, drawer(first, drawing("second")));

		// then
		assertDrawn(first, 200, 2000, 0, 2, actual);
	}

	@Test
	void draw_faceChanged_redrawsToldTheDifferencesAndRecordsFaceReviewCost() {
		// given
		var panelHead = new Head("A", 1, 700, 200, 800, 350);
		var portraitHead = new Head("A", 3, 300, 100, 400, 250);
		var portrait = new SourceImage(HeadCropperTest.image(portraitHead), "image/png");
		var first = new GeneratedImage(HeadCropperTest.image(panelHead), "image/png", 100, 1000);
		var second = drawing("second");
		var review = new PanelReview(passing().checks(), List.of(panelHead, portraitHead), "Add a candle");
		when(reviewClient.review(any(PanelReviewInput.class))).thenReturn(response(review), response(passing()));
		when(faceReviewClient.review(any(CaptionedImage.class), any(CaptionedImage.class)))
				.thenReturn(new ExtractionResponse<>(new FaceReview(List.of("older", "longer nose"),
						FaceReview.Verdict.DRIFTED), new TokenUsage(1500, 100)));
		var request = new PanelReviewLoop.Request(IMAGE_ID, COMIC_ID, BOOK_ID, STYLE, INPUT, PROMPT,
				List.of(BACKGROUND, portrait), MODEL, "comicId=100, panel=0");

		// when
		var actual = loop(BigDecimal.ZERO).draw(request, drawer(first, second));

		// then
		assertDrawn(second, 200, 2000, 100, 2, actual);
		assertEquals(new DrawCall(ComicPrompts.withFixes(PROMPT, List.of("person-A-face: older, longer nose")),
				List.of(BACKGROUND, portrait)), drawCalls.get(1));
		var attempt = savedAttempts().getFirst();
		assertEquals(List.of(75, "people: PASS\nperson-A-face: FAIL MAJOR - older, longer nose [close-ups of both heads]"
								 + "\nperson-A-face close-up: DRIFTED - older, longer nose", new BigDecimal("0.012000")),
				List.of(attempt.getScore(), attempt.getReview(), attempt.getReviewCostUsd()));
		verify(comicRepository).addUsage(COMIC_ID, 1500, 100, new BigDecimal("0.004000"), BigDecimal.ZERO);
		verify(bookRepository).addPortraitUsage(BOOK_ID, 1500, 100, new BigDecimal("0.004000"), BigDecimal.ZERO);
	}

	@Test
	void draw_reviewFails_keepsDrawingUnreviewed() {
		// given
		var drawing = drawing("first");
		when(reviewClient.review(any(PanelReviewInput.class))).thenThrow(new ExtractionException("refused"));

		// when
		var actual = loop(BigDecimal.ZERO).draw(REQUEST, drawer(drawing));

		// then
		assertDrawn(drawing, 100, 1000, null, 1, actual);
		var attempt = savedAttempts().getFirst();
		assertNull(attempt.getScore());
		assertEquals(BigDecimal.ZERO, attempt.getReviewCostUsd());
		verify(comicRepository, never()).addUsage(any(), anyLong(), anyLong(), any(), any());
	}

	@Test
	void draw_comicBudgetReached_stopsAfterFirstDrawing() {
		// given
		var drawing = drawing("first");
		when(reviewClient.review(any(PanelReviewInput.class)))
				.thenReturn(response(failing("", Severity.CRITICAL)));
		when(comicRepository.findById(COMIC_ID)).thenReturn(Optional.of(Comic.builder().id(COMIC_ID)
				.imageCostUsd(new BigDecimal("0.04")).build()));

		// when
		var actual = loop(new BigDecimal("0.05")).draw(REQUEST, drawer(drawing));

		// then
		assertDrawn(drawing, 100, 1000, 50, 1, actual);
		assertEquals(1, drawCalls.size());
	}

	@Test
	void draw_laterDrawingFails_keepsBestSoFar() {
		// given
		var first = drawing("first");
		when(reviewClient.review(any(PanelReviewInput.class)))
				.thenReturn(response(failing("Replace the coat", Severity.CRITICAL)));
		PanelReviewLoop.PanelDrawer drawer = (prompt, references) -> {
			drawCalls.add(new DrawCall(prompt, references));
			if (drawCalls.size() > 1) {
				throw new ImageGenerationException("Prompt blocked: SAFETY");
			}
			return first;
		};

		// when
		var actual = loop(BigDecimal.ZERO).draw(REQUEST, drawer);

		// then
		assertDrawn(first, 100, 1000, 50, 1, actual);
		assertEquals(2, drawCalls.size());
	}

	private PanelReviewLoop loop(BigDecimal budget) {
		var anthropic = new AnthropicProperties("key", "https://api.anthropic.com", "claude-haiku-5-5", 32000,
				new AnthropicProperties.Effort("medium", "low"), Duration.ofMinutes(1), 0, REVIEW_PRICING);
		var properties = new ComicProperties("claude-sonnet-5-5", "medium", "medium", REVIEW_PRICING, 1500, 1, 4,
				new ComicProperties.Image(MODEL.name(), List.of(MODEL)),
				new ComicProperties.ScriptReview(false, "claude-sonnet-5-5", "low", REVIEW_PRICING, 2),
				new ComicProperties.Review(true, "claude-sonnet-5-5", "low", REVIEW_PRICING, 3, 80, budget));
		return new PanelReviewLoop(reviewClient, new FaceChecker(faceReviewClient), attemptRepository, comicRepository, bookRepository,
				new CostCalculator(anthropic), properties);
	}

	private PanelReviewLoop.PanelDrawer drawer(GeneratedImage... drawings) {
		var queue = new ArrayDeque<>(List.of(drawings));
		return (prompt, references) -> {
			drawCalls.add(new DrawCall(prompt, references));
			return queue.removeFirst();
		};
	}

	private List<ComicPanelAttempt> savedAttempts() {
		var attempts = ArgumentCaptor.forClass(ComicPanelAttempt.class);
		verify(attemptRepository, atLeastOnce()).save(attempts.capture());
		return attempts.getAllValues();
	}

	private static void assertDrawn(GeneratedImage expected, long inputTokens, long outputTokens, Integer score,
									int attempts, PanelReviewLoop.Drawn actual) {
		assertSame(expected.bytes(), actual.image().bytes());
		assertEquals(List.of(expected.mimeType(), inputTokens, outputTokens, attempts), List.of(
				actual.image().mimeType(), actual.image().inputTokens(), actual.image().outputTokens(),
				actual.attempts()));
		assertEquals(score, actual.reviewScore());
	}

	private static GeneratedImage drawing(String name) {
		return new GeneratedImage(name.getBytes(StandardCharsets.UTF_8), "image/jpeg", 100, 1000);
	}

	private static PanelReview passing() {
		return new PanelReview(List.of(new Check("people", "", true, Severity.MINOR, ""),
				new Check("person-A-face", "both: thin face", true, Severity.MINOR, "")), List.of(), "");
	}

	private static PanelReview failing(String repair, Severity... severities) {
		return new PanelReview(Stream.of(severities)
				.map(severity -> new Check("person-A-outfit", "", false, severity, "wears a coat"))
				.toList(), List.of(), repair);
	}

	private static ExtractionResponse<PanelReview> response(PanelReview review) {
		return new ExtractionResponse<>(review, new TokenUsage(3000, 200));
	}

	private record DrawCall(String prompt, List<SourceImage> references) {
	}
}
