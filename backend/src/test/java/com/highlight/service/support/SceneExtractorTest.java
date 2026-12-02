package com.highlight.service.support;

import com.highlight.ai.ChunkScenes;
import com.highlight.ai.ExtractedScene;
import com.highlight.ai.ExtractedSettingClue;
import com.highlight.ai.ExtractionException;
import com.highlight.ai.ExtractionResponse;
import com.highlight.ai.RosterEntry;
import com.highlight.ai.SceneExtractionClient;
import com.highlight.ai.ScenePresence;
import com.highlight.ai.TokenUsage;
import com.highlight.entity.SettingClueCategory;
import com.highlight.entity.TimeOfDay;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

/**
 * The text is a title page and three passages of about 3,000 characters, each long enough to be a gap.
 */
@ExtendWith(MockitoExtension.class)
class SceneExtractorTest {

	private static final Long BOOK_ID = 37L;

	private static final String TITLE_PAGE = "Title page opens here. All rights reserved by them.";

	private static final String FIRST = passage("First");

	private static final String SECOND = passage("Second");

	private static final String THIRD = passage("Third");

	private static final String TEXT = String.join("\n\n", TITLE_PAGE, FIRST, SECOND, THIRD);

	private static final BookChunk CHUNK = new BookChunk(0, 0, TEXT.length(),
			List.of(new ChunkSegment(0, "One", 0, TEXT.length(), false)));

	private static final List<RosterEntry> ROSTER = List.of(new RosterEntry("Anna", List.of()));

	private static final List<String> LOCATIONS = List.of("Kitchen");

	private static final ExtractedSettingClue CLUE = new ExtractedSettingClue(SettingClueCategory.PERIOD, "old", "old", 1);

	private static final ExtractedSettingClue GAP_CLUE = new ExtractedSettingClue(SettingClueCategory.REGION, "far", "far", 1);

	@Mock
	private SceneExtractionClient client;

	private SceneExtractor extractor;

	@BeforeEach
	void setUp() {
		extractor = new SceneExtractor(client, new SceneLocator(new QuoteLocator()), new SceneCoverage());
	}

	@Test
	void extract_everythingCovered_oneCall() {
		// given
		var scenes = List.of(titlePage(), scene("First"), scene("Second"), scene("Third"));
		givenChunkCall(scenes);
		var expected = new SceneExtraction(scenes, List.of(CLUE), new TokenUsage(1000, 100), 0);

		// when
		var actual = extractor.extract(BOOK_ID, TEXT, CHUNK, ROSTER, LOCATIONS);

		// then
		assertEquals(expected, actual);
	}

	@Test
	void extract_stoppedAfterFrontMatter_restAskedForWithoutFrontMatter() {
		// given
		givenChunkCall(List.of(titlePage()));
		givenGapCall(TEXT.indexOf(FIRST), TEXT.length(), List.of(scene("First"), scene("Second"), scene("Third")));
		var expected = new SceneExtraction(List.of(titlePage(), scene("First"), scene("Second"), scene("Third")),
				List.of(CLUE, GAP_CLUE), new TokenUsage(1500, 150), 0);

		// when
		var actual = extractor.extract(BOOK_ID, TEXT, CHUNK, ROSTER, LOCATIONS);

		// then
		assertEquals(expected, actual);
	}

	@Test
	void extract_middleAndTailMissing_eachAskedForAndMergedInReadingOrder() {
		// given
		var text = String.join("\n\n", FIRST, SECOND, THIRD, passage("Fourth"));
		var chunk = new BookChunk(0, 0, text.length(), List.of(new ChunkSegment(0, "One", 0, text.length(), false)));
		when(client.extractScenes(chunk.promptText(text), "", ROSTER, LOCATIONS))
				.thenReturn(response(List.of(scene("First"), scene("Third")), CLUE, 1000, 100));
		givenGapCall(text, chunk, text.indexOf(SECOND), text.indexOf(SECOND) + SECOND.length(), List.of(scene("Second")));
		givenGapCall(text, chunk, text.indexOf("Fourth opens"), text.length(), List.of(scene("Fourth")));
		var expected = new SceneExtraction(List.of(scene("First"), scene("Second"), scene("Third"), scene("Fourth")),
				List.of(CLUE, GAP_CLUE, GAP_CLUE), new TokenUsage(2000, 200), 0);

		// when
		var actual = extractor.extract(BOOK_ID, text, chunk, ROSTER, LOCATIONS);

		// then
		assertEquals(expected, actual);
	}

	@Test
	void extract_nonNarrativeEntryOverWholeChunk_textAfterItsStartAskedFor() {
		// given
		var swallowing = entry(false, "Title page opens here", "Third closes there", false);
		givenChunkCall(List.of(swallowing));
		givenGapCall(TEXT.indexOf("All rights"), TEXT.length(), List.of(scene("First"), scene("Second"), scene("Third")));
		var expected = new SceneExtraction(List.of(swallowing, scene("First"), scene("Second"), scene("Third")),
				List.of(CLUE, GAP_CLUE), new TokenUsage(1500, 150), 0);

		// when
		var actual = extractor.extract(BOOK_ID, TEXT, CHUNK, ROSTER, LOCATIONS);

		// then
		assertEquals(expected, actual);
	}

	@Test
	void extract_sceneNotLocatedInsideFilledGap_replacedByScenesOfTheGap() {
		// given
		givenChunkCall(List.of(titlePage(), scene("First"), entry(true, "never written", "nor this", false),
				scene("Third")));
		givenGapCall(TEXT.indexOf(SECOND), TEXT.indexOf(SECOND) + SECOND.length(), List.of(scene("Second")));
		var expected = new SceneExtraction(List.of(titlePage(), scene("First"), scene("Second"), scene("Third")),
				List.of(CLUE, GAP_CLUE), new TokenUsage(1500, 150), 0);

		// when
		var actual = extractor.extract(BOOK_ID, TEXT, CHUNK, ROSTER, LOCATIONS);

		// then
		assertEquals(expected, actual);
	}

	@Test
	void extract_gapContinuesSceneBeforeIt_joinedToThatScene() {
		// given: the last scene's end quote is wrong, so only its start quote is covered
		var third = new ExtractedScene(true, "Third opens here", "never written", 1, false, "They meet.", false,
				List.of(new ScenePresence("Anna", false)), "", "", "", TimeOfDay.DAY, "", false, "");
		var continuation = new ExtractedScene(true, "filler filler filler", "Third closes there", 1, true, "They part.",
				true, List.of(new ScenePresence("Ben", true)), "Kitchen", "warm", "a warm kitchen", TimeOfDay.DAY, "",
				false, "");
		givenChunkCall(List.of(titlePage(), scene("First"), scene("Second"), third));
		givenGapCall(TEXT.indexOf("Third opens here") + "Third opens here".length(), TEXT.length(),
				List.of(continuation));
		var joined = new ExtractedScene(true, "Third opens here", "Third closes there", 1, false,
				"They meet. They part.", true, List.of(new ScenePresence("Anna", false), new ScenePresence("Ben", true)),
				"Kitchen", "warm", "a warm kitchen", TimeOfDay.DAY, "", false, "");
		var expected = new SceneExtraction(List.of(titlePage(), scene("First"), scene("Second"), joined),
				List.of(CLUE, GAP_CLUE), new TokenUsage(1500, 150), 0);

		// when
		var actual = extractor.extract(BOOK_ID, TEXT, CHUNK, ROSTER, LOCATIONS);

		// then
		assertEquals(expected, actual);
	}

	@Test
	void extract_openingContinuationWithoutStart_keptWhenLaterGapIsFilled() {
		// given
		var opening = entry(true, "never written", "First closes there", true);
		givenChunkCall(List.of(opening, scene("Third")));
		givenGapCall(TEXT.indexOf(SECOND), TEXT.indexOf(SECOND) + SECOND.length(), List.of(scene("Second")));
		var expected = new SceneExtraction(List.of(opening, scene("Second"), scene("Third")), List.of(CLUE, GAP_CLUE),
				new TokenUsage(1500, 150), 0);

		// when
		var actual = extractor.extract(BOOK_ID, TEXT, CHUNK, ROSTER, LOCATIONS);

		// then
		assertEquals(expected, actual);
	}

	@Test
	void extract_gapCallFindsNothing_firstResultKeptAndGapReported() {
		// given
		givenChunkCall(List.of(titlePage(), scene("First"), scene("Second")));
		givenGapCall(TEXT.indexOf(THIRD), TEXT.length(), List.of(entry(true, "never written", "nor this", false)));
		var expected = new SceneExtraction(List.of(titlePage(), scene("First"), scene("Second")),
				List.of(CLUE, GAP_CLUE), new TokenUsage(1500, 150), THIRD.length());

		// when
		var actual = extractor.extract(BOOK_ID, TEXT, CHUNK, ROSTER, LOCATIONS);

		// then
		assertEquals(expected, actual);
	}

	@Test
	void extract_gapCallFails_firstResultKeptAndGapReported() {
		// given
		givenChunkCall(List.of(titlePage(), scene("First"), scene("Second")));
		var part = CHUNK.slice(TEXT.indexOf(THIRD), TEXT.length());
		when(client.extractScenes(part.promptText(TEXT), previousText(TEXT, part.startOffset()), ROSTER, LOCATIONS))
				.thenThrow(new ExtractionException("Model stopped with refusal"));
		var expected = new SceneExtraction(List.of(titlePage(), scene("First"), scene("Second")), List.of(CLUE),
				new TokenUsage(1000, 100), THIRD.length());

		// when
		var actual = extractor.extract(BOOK_ID, TEXT, CHUNK, ROSTER, LOCATIONS);

		// then
		assertEquals(expected, actual);
	}

	@Test
	void extract_chunkCallFails_shouldThrowException() {
		// given
		when(client.extractScenes(CHUNK.promptText(TEXT), "", ROSTER, LOCATIONS))
				.thenThrow(new ExtractionException("Model stopped with refusal"));

		// when / then
		assertThrows(ExtractionException.class, () -> extractor.extract(BOOK_ID, TEXT, CHUNK, ROSTER, LOCATIONS));
	}

	private void givenChunkCall(List<ExtractedScene> scenes) {
		when(client.extractScenes(CHUNK.promptText(TEXT), "", ROSTER, LOCATIONS))
				.thenReturn(response(scenes, CLUE, 1000, 100));
	}

	private void givenGapCall(int start, int end, List<ExtractedScene> scenes) {
		givenGapCall(TEXT, CHUNK, start, end, scenes);
	}

	private void givenGapCall(String text, BookChunk chunk, int start, int end, List<ExtractedScene> scenes) {
		var gapStart = start;
		while (Character.isWhitespace(text.charAt(gapStart))) {
			gapStart++;
		}
		var part = chunk.slice(gapStart, end);
		when(client.extractScenes(part.promptText(text), previousText(text, gapStart), ROSTER, LOCATIONS))
				.thenReturn(response(scenes, GAP_CLUE, 500, 50));
	}

	private static String previousText(String text, int start) {
		return text.substring(Math.max(0, start - 3000), start).strip();
	}

	private static ExtractionResponse<ChunkScenes> response(List<ExtractedScene> scenes, ExtractedSettingClue clue,
															long inputTokens, long outputTokens) {
		return new ExtractionResponse<>(new ChunkScenes(scenes, List.of(clue)),
				new TokenUsage(inputTokens, outputTokens));
	}

	private static String passage(String name) {
		return name + " opens here " + "filler ".repeat(420) + name + " closes there";
	}

	private static ExtractedScene titlePage() {
		return entry(false, "Title page opens here", "reserved by them", false);
	}

	private static ExtractedScene scene(String name) {
		return entry(true, name + " opens here", name + " closes there", false);
	}

	private static ExtractedScene entry(boolean narrative, String startQuote, String endQuote,
										boolean continuesPrevious) {
		return new ExtractedScene(narrative, startQuote, endQuote, 1, continuesPrevious, "", false, List.of(), "", "",
				"", TimeOfDay.UNKNOWN, "", false, "");
	}
}
