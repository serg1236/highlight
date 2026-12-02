package com.highlight.ai;

import com.highlight.ai.PanelReview.Check;
import com.highlight.ai.PanelReview.Severity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class PanelReviewTest {

	@ParameterizedTest
	@CsvSource({
			"0, 0, 0, 0, 100",
			"0, 0, 1, 5, 95",
			"0, 0, 4, 20, 80",
			"0, 1, 0, 25, 75",
			"1, 0, 0, 50, 50",
			"1, 1, 1, 80, 20",
			"2, 0, 0, 100, 0",
			"2, 2, 0, 150, 0"
	})
	void score_failedChecks_takesTheirPenaltiesOffDownToZero(int critical, int major, int minor, int expectedPenalty,
															 int expectedScore) {
		// given
		var checks = new ArrayList<Check>();
		checks.addAll(Collections.nCopies(critical, check(false, Severity.CRITICAL)));
		checks.addAll(Collections.nCopies(major, check(false, Severity.MAJOR)));
		checks.addAll(Collections.nCopies(minor, check(false, Severity.MINOR)));
		var review = new PanelReview(checks, List.of(), "");

		// when
		var actual = List.of(review.penalty(), review.score());

		// then
		assertEquals(List.of(expectedPenalty, expectedScore), actual);
	}

	@Test
	void score_passedCheckWithSeverity_costsNothing() {
		assertEquals(100, new PanelReview(List.of(check(true, Severity.CRITICAL)), List.of(), "").score());
	}

	@Test
	void hasCriticalFailure_onlyPassedCheckIsCritical_returnsFalse() {
		assertFalse(new PanelReview(List.of(check(true, Severity.CRITICAL), check(false, Severity.MAJOR)),
				List.of(), "")
				.hasCriticalFailure());
	}

	@ParameterizedTest
	@CsvSource({
			"true, MINOR, MAJOR, MAJOR",
			"false, MINOR, CRITICAL, CRITICAL",
			"false, CRITICAL, MAJOR, CRITICAL"
	})
	void withFailures_sameItem_keepsTheMoreSevereAndRemovesRepair(boolean pass, Severity own, Severity failure,
																  Severity expected) {
		// given
		var other = new Check("text", "", true, Severity.MINOR, "");
		var review = new PanelReview(List.of(check(pass, own), other), List.of(), "Remove the letters");

		// when
		var actual = review.withFailures(List.of(check(false, failure)));

		// then
		assertEquals(new PanelReview(List.of(check(false, expected), other), List.of(), ""), actual);
	}

	@Test
	void withFailures_none_returnsReviewWithItsRepair() {
		// given
		var review = new PanelReview(List.of(check(false, Severity.MAJOR)), List.of(), "Remove the letters");

		// when
		var actual = review.withFailures(List.of());

		// then
		assertEquals(review, actual);
	}

	private static Check check(boolean pass, Severity severity) {
		return new Check("people", "", pass, severity, "");
	}
}
