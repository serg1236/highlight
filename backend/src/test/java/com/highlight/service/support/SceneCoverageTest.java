package com.highlight.service.support;

import com.highlight.ai.ExtractedScene;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SceneCoverageTest {

	private static final int LENGTH = 10_000;

	private static final String TEXT = "x".repeat(LENGTH);

	private static final BookChunk CHUNK = new BookChunk(0, 0, LENGTH, List.of());

	private final SceneCoverage coverage = new SceneCoverage();

	@Test
	void gaps_everythingCovered_none() {
		// given
		var scenes = List.of(located(true, 0, 6000, true), located(true, 6000, LENGTH, true));

		// when
		var actual = coverage.gaps(TEXT, CHUNK, scenes);

		// then
		assertEquals(List.of(), actual);
	}

	@Test
	void gaps_noScenes_wholeChunk() {
		// when
		var actual = coverage.gaps(TEXT, CHUNK, List.of());

		// then
		assertEquals(List.of(new TextSpan(0, LENGTH)), actual);
	}

	@Test
	void gaps_uncoveredStartMiddleAndEnd() {
		// given
		var scenes = List.of(located(true, 2000, 3000, true), located(true, 5500, 7000, true));
		var expected = List.of(new TextSpan(0, 2000), new TextSpan(3000, 5500), new TextSpan(7000, LENGTH));

		// when
		var actual = coverage.gaps(TEXT, CHUNK, scenes);

		// then
		assertEquals(expected, actual);
	}

	@ParameterizedTest
	@CsvSource({"1999, 0", "2000, 1"})
	void gaps_uncoveredLength_onlyFromMinimum(int length, int expectedGaps) {
		// given
		var scenes = List.of(located(true, 0, LENGTH - length, true));

		// when
		var actual = coverage.gaps(TEXT, CHUNK, scenes).size();

		// then
		assertEquals(expectedGaps, actual);
	}

	@Test
	void gaps_whitespaceAroundGap_trimmed() {
		// given
		var text = "x".repeat(100) + "\n\n" + "x".repeat(3000) + "\n\n";
		var chunk = new BookChunk(0, 0, text.length(), List.of());

		// when
		var actual = coverage.gaps(text, chunk, List.of(located(true, 0, 100, true)));

		// then
		assertEquals(List.of(new TextSpan(102, 3102)), actual);
	}

	@Test
	void gaps_punctuationClosingTheSceneBefore_leftOut() {
		// given
		var text = "x".repeat(100) + ".\"\n\n\"" + "x".repeat(3000);
		var chunk = new BookChunk(0, 0, text.length(), List.of());

		// when
		var actual = coverage.gaps(text, chunk, List.of(located(true, 0, 100, true)));

		// then
		assertEquals(List.of(new TextSpan(104, text.length())), actual);
	}

	@Test
	void gaps_openingQuoteAtChunkStart_kept() {
		// given
		var text = "\"" + "x".repeat(3000);
		var chunk = new BookChunk(0, 0, text.length(), List.of());

		// when
		var actual = coverage.gaps(text, chunk, List.of());

		// then
		assertEquals(List.of(new TextSpan(0, text.length())), actual);
	}

	@Test
	void gaps_endQuoteMissing_coversUpToNextSceneButLastOnlyItsStartQuote() {
		// given
		var scenes = List.of(located(true, 0, 5000, false), located(true, 5000, LENGTH, false));

		// when
		var actual = coverage.gaps(TEXT, CHUNK, scenes);

		// then
		assertEquals(List.of(new TextSpan(5010, LENGTH)), actual);
	}

	@Test
	void gaps_nonNarrativeWithoutEndQuote_coversOnlyItsStartQuote() {
		// given
		var scenes = List.of(located(false, 0, 4000, false), located(true, 4000, LENGTH, true));

		// when
		var actual = coverage.gaps(TEXT, CHUNK, scenes);

		// then
		assertEquals(List.of(new TextSpan(10, 4000)), actual);
	}

	@ParameterizedTest
	@CsvSource({"5000, 0", "5001, 1"})
	void gaps_nonNarrativeLength_trustedUpToMaximum(int length, int expectedGaps) {
		// given
		var scenes = List.of(located(false, 0, length, true), located(true, length, LENGTH, true));

		// when
		var actual = coverage.gaps(TEXT, CHUNK, scenes).size();

		// then
		assertEquals(expectedGaps, actual);
	}

	@ParameterizedTest
	@CsvSource({"true, true, 0", "true, false, 1", "false, true, 1"})
	void gaps_firstSceneWithoutStart_coversFromChunkStartOnlyAsEndedContinuation(boolean continuesPrevious,
																			  boolean endFound, int expectedGaps) {
		// given
		var scene = new ExtractedScene(true, "start", "end", 1, continuesPrevious, "", false, List.of(), "", "", "",
				null, "", false, "");
		var scenes = List.of(new LocatedScene(scene, Optional.empty(), 5000, endFound),
				located(true, 5000, LENGTH, true));

		// when
		var actual = coverage.gaps(TEXT, CHUNK, scenes).size();

		// then
		assertEquals(expectedGaps, actual);
	}

	private static LocatedScene located(boolean narrative, int start, int end, boolean endFound) {
		var scene = new ExtractedScene(narrative, "start", "end", 1, false, "", false, List.of(), "", "", "", null, "",
				false, "");
		return new LocatedScene(scene, Optional.of(new TextSpan(start, start + 10)), end, endFound);
	}
}
