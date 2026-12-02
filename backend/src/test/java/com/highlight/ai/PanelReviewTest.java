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
		var review = new PanelReview(checks, "");

		// when
		var actual = List.of(review.penalty(), review.score());

		// then
		assertEquals(List.of(expectedPenalty, expectedScore), actual);
	}

	@Test
	void score_passedCheckWithSeverity_costsNothing() {
		assertEquals(100, new PanelReview(List.of(check(true, Severity.CRITICAL)), "").score());
	}

	@Test
	void hasCriticalFailure_onlyPassedCheckIsCritical_returnsFalse() {
		assertFalse(new PanelReview(List.of(check(true, Severity.CRITICAL), check(false, Severity.MAJOR)), "")
				.hasCriticalFailure());
	}

	private static Check check(boolean pass, Severity severity) {
		return new Check("people", "", pass, severity, "");
	}
}
