package com.highlight.service.support;

import com.highlight.ai.ComicScript;
import com.highlight.ai.ComicScriptClient;
import com.highlight.ai.ComicScriptInput;
import com.highlight.ai.ExtractionException;
import com.highlight.ai.ExtractionResponse;
import com.highlight.ai.ScriptReview;
import com.highlight.ai.ScriptReviewClient;
import com.highlight.ai.ScriptReviewInput;
import com.highlight.ai.TokenUsage;
import com.highlight.config.AnthropicProperties;
import com.highlight.config.ComicProperties;
import com.highlight.config.ImageProperties;
import com.highlight.entity.TimeOfDay;
import com.highlight.repository.BookRepository;
import com.highlight.repository.ComicRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ScriptReviewLoopTest {

	private static final Long COMIC_ID = 100L;

	private static final Long BOOK_ID = 1L;

	private static final String SCENE = "\"Where did you get it?\" \"From the case.\"";

	private static final AnthropicProperties.Pricing SCRIPT_PRICING = pricing("2.00", "10.00");

	private static final AnthropicProperties.Pricing REVIEW_PRICING = pricing("1.00", "5.00");

	private static final TokenUsage REVIEW_USAGE = new TokenUsage(3000, 200);

	/**
	 * 3000 x 1.00 + 200 x 5.00 per million tokens.
	 */
	private static final BigDecimal REVIEW_COST = new BigDecimal("0.004000");

	private static final TokenUsage REPAIR_USAGE = new TokenUsage(4000, 1000);

	/**
	 * 4000 x 2.00 + 1000 x 10.00 per million tokens.
	 */
	private static final BigDecimal REPAIR_COST = new BigDecimal("0.018000");

	private static final ComicScriptInput INPUT = new ComicScriptInput("", SCENE, "", null, null, TimeOfDay.DAY, null,
			List.of(), List.of(), "the office", 2);

	private static final ComicScript FIRST = script("Where did you get it?");

	private static final ComicScript SECOND = script("From the case.");

	private static final ComicScript THIRD = script("Where did you get it? From the case.");

	private static final ScriptReview.Issue FIRST_BREAK = issue(1, ScriptReview.Severity.BREAK);

	private static final ScriptReview.Issue SECOND_BREAK = issue(2, ScriptReview.Severity.BREAK);

	private static final ScriptReview.Issue MINOR = issue(1, ScriptReview.Severity.MINOR);

	private static final ScriptReviewLoop.Request REQUEST = new ScriptReviewLoop.Request(COMIC_ID, BOOK_ID, INPUT,
			FIRST);

	@Mock
	private ScriptReviewClient reviewClient;

	@Mock
	private ComicScriptClient scriptClient;

	@Mock
	private ComicRepository comicRepository;

	@Mock
	private BookRepository bookRepository;

	private final ScriptTranscript transcript = new ScriptTranscript(new QuoteLocator());

	@Test
	void improve_onlyMinorIssues_keepsTheScript() {
		// given
		givenReview(FIRST, MINOR);

		// when
		var actual = loop(true, 2).improve(REQUEST);

		// then
		assertEquals(FIRST, actual);
		verify(scriptClient, never()).revise(any(), any(), any());
	}

	@Test
	void improve_recordsTheReviewsUsageOnComicAndBook() {
		// given
		givenReview(FIRST);

		// when
		loop(true, 2).improve(REQUEST);

		// then
		verify(comicRepository).addUsage(COMIC_ID, 3000, 200, REVIEW_COST, BigDecimal.ZERO);
		verify(bookRepository).addPortraitUsage(BOOK_ID, 3000, 200, REVIEW_COST, BigDecimal.ZERO);
	}

	@Test
	void improve_brokenDialog_returnsTheRepairedScript() {
		// given
		givenReview(FIRST, FIRST_BREAK, MINOR);
		givenRepair(FIRST, SECOND, FIRST_BREAK, MINOR);
		givenReview(SECOND);

		// when
		var actual = loop(true, 2).improve(REQUEST);

		// then
		assertEquals(SECOND, actual);
	}

	@Test
	void improve_recordsTheRepairsUsageAtTheScriptPrice() {
		// given
		givenReview(FIRST, FIRST_BREAK);
		givenRepair(FIRST, SECOND, FIRST_BREAK);
		givenReview(SECOND);

		// when
		loop(true, 2).improve(REQUEST);

		// then
		verify(comicRepository).addUsage(COMIC_ID, 4000, 1000, REPAIR_COST, BigDecimal.ZERO);
		verify(bookRepository).addPortraitUsage(BOOK_ID, 4000, 1000, REPAIR_COST, BigDecimal.ZERO);
	}

	@Test
	void improve_fewerBreaksButNotNone_repairsTheBetterScriptAgain() {
		// given
		givenReview(FIRST, FIRST_BREAK, SECOND_BREAK);
		givenRepair(FIRST, SECOND, FIRST_BREAK, SECOND_BREAK);
		givenReview(SECOND, SECOND_BREAK);
		givenRepair(SECOND, THIRD, SECOND_BREAK);
		givenReview(THIRD);

		// when
		var actual = loop(true, 2).improve(REQUEST);

		// then
		assertEquals(THIRD, actual);
	}

	@Test
	void improve_repairLimitReached_keepsTheBestScript() {
		// given
		givenReview(FIRST, FIRST_BREAK, SECOND_BREAK);
		givenRepair(FIRST, SECOND, FIRST_BREAK, SECOND_BREAK);
		givenReview(SECOND, SECOND_BREAK);

		// when
		var actual = loop(true, 1).improve(REQUEST);

		// then
		assertEquals(SECOND, actual);
	}

	@Test
	void improve_repairDoesNotHelp_keepsTheFirstScript() {
		// given
		givenReview(FIRST, FIRST_BREAK);
		givenRepair(FIRST, SECOND, FIRST_BREAK);
		givenReview(SECOND, SECOND_BREAK);

		// when
		var actual = loop(true, 2).improve(REQUEST);

		// then
		assertEquals(FIRST, actual);
	}

	@Test
	void improve_noRepairsAllowed_onlyReviews() {
		// given
		givenReview(FIRST, FIRST_BREAK);

		// when
		var actual = loop(true, 0).improve(REQUEST);

		// then
		assertEquals(FIRST, actual);
		verify(scriptClient, never()).revise(any(), any(), any());
	}

	@Test
	void improve_reviewFails_keepsTheScript() {
		// given
		when(reviewClient.review(reviewInput(FIRST))).thenThrow(new ExtractionException("refused"));

		// when
		var actual = loop(true, 2).improve(REQUEST);

		// then
		assertEquals(FIRST, actual);
	}

	@Test
	void improve_repairFails_keepsTheScript() {
		// given
		givenReview(FIRST, FIRST_BREAK);
		when(scriptClient.revise(INPUT, FIRST, List.of(FIRST_BREAK))).thenThrow(new ExtractionException("refused"));

		// when
		var actual = loop(true, 2).improve(REQUEST);

		// then
		assertEquals(FIRST, actual);
	}

	@Test
	void improve_reviewOfTheRepairFails_keepsTheReviewedScript() {
		// given
		givenReview(FIRST, FIRST_BREAK);
		givenRepair(FIRST, SECOND, FIRST_BREAK);
		when(reviewClient.review(reviewInput(SECOND))).thenThrow(new ExtractionException("refused"));

		// when
		var actual = loop(true, 2).improve(REQUEST);

		// then
		assertEquals(FIRST, actual);
	}

	@Test
	void improve_disabled_returnsTheScriptUnreviewed() {
		// when
		var actual = loop(false, 2).improve(REQUEST);

		// then
		assertEquals(FIRST, actual);
		verify(reviewClient, never()).review(any());
	}

	private ScriptReviewLoop loop(boolean enabled, int maxRepairs) {
		var imagePricing = new ImageProperties.Pricing(BigDecimal.ONE, BigDecimal.ONE);
		var properties = new ComicProperties("claude-sonnet-5-5", "medium", "medium", SCRIPT_PRICING, 1500, 1, 4,
				new ComicProperties.Image("gemini-3.1-flash-image", List.of(new ComicProperties.ImageModel(
						"gemini-3.1-flash-image", imagePricing))),
				new ComicProperties.ScriptReview(enabled, "claude-sonnet-5-5", "medium", REVIEW_PRICING, maxRepairs),
				new ComicProperties.Review(false, "claude-sonnet-5-5", "low", REVIEW_PRICING, 3, 80, BigDecimal.ZERO));
		var anthropic = new AnthropicProperties("key", "https://api.anthropic.com", "claude-haiku-5-5", 32000,
				new AnthropicProperties.Effort("medium", "low"), Duration.ofMinutes(1), 0, SCRIPT_PRICING);
		return new ScriptReviewLoop(reviewClient, scriptClient, transcript, comicRepository, bookRepository,
				new CostCalculator(anthropic), properties);
	}

	private void givenReview(ComicScript script, ScriptReview.Issue... issues) {
		when(reviewClient.review(reviewInput(script))).thenReturn(new ExtractionResponse<>(
				new ScriptReview(List.of(issues)), REVIEW_USAGE));
	}

	private void givenRepair(ComicScript script, ComicScript repaired, ScriptReview.Issue... issues) {
		when(scriptClient.revise(INPUT, script, List.of(issues))).thenReturn(new ExtractionResponse<>(repaired,
				REPAIR_USAGE));
	}

	private ScriptReviewInput reviewInput(ComicScript script) {
		return new ScriptReviewInput("the office", 2, transcript.render(script, SCENE), SCENE);
	}

	private static ComicScript script(String quote) {
		var panel = new ComicScript.Panel(null, null, 0, List.of(), "an office", "",
				List.of(new ComicScript.Line("Mayor", quote, "")), "", null, null);
		return new ComicScript(List.of(), List.of(panel), List.of());
	}

	private static ScriptReview.Issue issue(int panel, ScriptReview.Severity severity) {
		return new ScriptReview.Issue(panel, severity, "the question has no answer", "add \"From the case.\"");
	}

	private static AnthropicProperties.Pricing pricing(String input, String output) {
		return new AnthropicProperties.Pricing(new BigDecimal(input), new BigDecimal(output), 1_000_000,
				new BigDecimal(input), new BigDecimal(output));
	}
}
