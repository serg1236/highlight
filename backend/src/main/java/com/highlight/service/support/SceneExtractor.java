package com.highlight.service.support;

import com.highlight.ai.ChunkScenes;
import com.highlight.ai.ExtractedScene;
import com.highlight.ai.ExtractionException;
import com.highlight.ai.ExtractionResponse;
import com.highlight.ai.RosterEntry;
import com.highlight.ai.SceneExtractionClient;
import com.highlight.ai.TokenUsage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Extracts the scenes of one chunk and makes sure the model did not stop early: text no scene covers (see
 * {@link SceneCoverage}) is sent again on its own, once per gap, and its scenes are merged in reading order. Keeps no
 * state, so chunks can run concurrently.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SceneExtractor {

	/**
	 * Characters of book text before an excerpt that its call sees, to tell whether the excerpt opens inside a scene.
	 */
	private static final int PREVIOUS_TEXT_CHARS = 3000;

	private final SceneExtractionClient client;

	private final SceneLocator locator;

	private final SceneCoverage coverage;

	/**
	 * @throws ExtractionException when the call for the whole chunk returns no usable result; a failed call for a gap
	 *                             only leaves the gap open
	 */
	public SceneExtraction extract(Long bookId, String text, BookChunk chunk, List<RosterEntry> knownCharacters,
								   List<String> knownLocations) {
		var response = call(text, chunk, knownCharacters, knownLocations);
		var usage = response.usage();
		var clues = new ArrayList<>(response.result().settingClues());
		var located = locator.locate(text, chunk, response.result().scenes());
		var gaps = coverage.gaps(text, chunk, located);
		if (gaps.isEmpty()) {
			return new SceneExtraction(response.result().scenes(), clues, usage, 0);
		}
		var fills = new ArrayList<GapFill>();
		for (var gap : gaps) {
			log.warn("Text not covered by scenes, asking again: bookId={}, chunk={}, start={}, end={}, chars={}", bookId,
					chunk.index(), gap.start(), gap.end(), gap.end() - gap.start());
			var part = chunk.slice(gap.start(), gap.end());
			var gapResponse = callForGap(bookId, text, part, knownCharacters, knownLocations);
			if (gapResponse.isEmpty()) {
				continue;
			}
			usage = sum(usage, gapResponse.get().usage());
			clues.addAll(gapResponse.get().result().settingClues());
			var found = locator.locate(text, part, gapResponse.get().result().scenes()).stream()
					.filter(scene -> scene.start().isPresent())
					.toList();
			if (!found.isEmpty()) {
				fills.add(new GapFill(gap, found));
			}
		}
		var scenes = merge(chunk, located, fills);
		var uncoveredChars = reportRemaining(bookId, text, chunk, scenes);
		return new SceneExtraction(scenes, clues, usage, uncoveredChars);
	}

	private ExtractionResponse<ChunkScenes> call(String text, BookChunk chunk, List<RosterEntry> knownCharacters,
												 List<String> knownLocations) {
		return client.extractScenes(chunk.promptText(text), previousText(text, chunk), knownCharacters,
				knownLocations);
	}

	private Optional<ExtractionResponse<ChunkScenes>> callForGap(Long bookId, String text, BookChunk part,
																 List<RosterEntry> knownCharacters,
																 List<String> knownLocations) {
		try {
			return Optional.of(call(text, part, knownCharacters, knownLocations));
		} catch (ExtractionException e) {
			log.warn("Call for uncovered text failed: bookId={}, chunk={}, start={}, end={}", bookId, part.index(),
					part.startOffset(), part.endOffset(), e);
			return Optional.empty();
		}
	}

	/**
	 * Entries without a location that were reported where a filled gap is are dropped, because the gap's own call
	 * reports their text again. A first scene of a gap that continues the scene before the gap is joined to it.
	 */
	private List<ExtractedScene> merge(BookChunk chunk, List<LocatedScene> located, List<GapFill> fills) {
		var positioned = new ArrayList<PositionedScene>();
		var position = chunk.startOffset();
		for (var i = 0; i < located.size(); i++) {
			var entry = located.get(i);
			position = entry.start().map(TextSpan::start).orElse(position);
			var range = new TextSpan(position, nextStart(located, i, chunk.endOffset()));
			var openingContinuation = i == 0 && coverage.isOpeningContinuation(entry);
			var replaceable = entry.start().isEmpty() && !openingContinuation;
			if (!replaceable || fills.stream().noneMatch(fill -> overlaps(fill.gap(), range))) {
				positioned.add(new PositionedScene(position, entry.start().isPresent(), entry.scene()));
			}
		}
		for (var fill : fills) {
			addFill(positioned, fill);
		}
		return positioned.stream()
				.sorted(Comparator.comparingInt(PositionedScene::position))
				.map(PositionedScene::scene)
				.toList();
	}

	private static void addFill(List<PositionedScene> positioned, GapFill fill) {
		var scenes = fill.scenes();
		var first = scenes.getFirst();
		var previous = positioned.stream()
				.filter(entry -> entry.position() < fill.gap().start())
				.max(Comparator.comparingInt(PositionedScene::position));
		var joins = first.scene().narrative() && first.scene().continuesPrevious()
					&& previous.filter(entry -> entry.located() && entry.scene().narrative()).isPresent()
					&& startOf(first) - fill.gap().start() < SceneCoverage.MIN_GAP_CHARS;
		if (joins) {
			positioned.set(positioned.indexOf(previous.get()), new PositionedScene(previous.get().position(), true,
					previous.get().scene().continuedBy(first.scene())));
		}
		scenes.stream()
				.skip(joins ? 1 : 0)
				.map(scene -> new PositionedScene(startOf(scene), true, scene.scene()))
				.forEach(positioned::add);
	}

	private static boolean overlaps(TextSpan first, TextSpan second) {
		return first.start() < second.end() && second.start() < first.end();
	}

	private static int startOf(LocatedScene scene) {
		return scene.start().orElseThrow().start();
	}

	private static int nextStart(List<LocatedScene> located, int index, int chunkEnd) {
		return located.stream()
				.skip(index + 1L)
				.flatMap(next -> next.start().stream())
				.map(TextSpan::start)
				.findFirst()
				.orElse(chunkEnd);
	}

	private int reportRemaining(Long bookId, String text, BookChunk chunk, List<ExtractedScene> scenes) {
		var remaining = coverage.gaps(text, chunk, locator.locate(text, chunk, scenes));
		remaining.forEach(gap -> log.warn("Text still not covered by scenes: bookId={}, chunk={}, start={}, end={}, "
										  + "chars={}", bookId, chunk.index(), gap.start(), gap.end(), gap.end() - gap.start()));
		return remaining.stream().mapToInt(gap -> gap.end() - gap.start()).sum();
	}

	private static String previousText(String text, BookChunk chunk) {
		return text.substring(Math.max(0, chunk.startOffset() - PREVIOUS_TEXT_CHARS), chunk.startOffset()).strip();
	}

	private static TokenUsage sum(TokenUsage first, TokenUsage second) {
		return new TokenUsage(first.inputTokens() + second.inputTokens(),
				first.outputTokens() + second.outputTokens());
	}

	private record GapFill(TextSpan gap, List<LocatedScene> scenes) {
	}

	private record PositionedScene(int position, boolean located, ExtractedScene scene) {
	}
}
