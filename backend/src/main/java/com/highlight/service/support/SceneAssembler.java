package com.highlight.service.support;

import com.highlight.ai.ExtractedScene;
import com.highlight.ai.ScenePresence;
import com.highlight.entity.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.stream.Stream;

/**
 * Turns the scenes reported per chunk into scenes of the whole book. Offsets come from locating the start and
 * end quotes in the book text, never from the model:
 * <ul>
 * <li>A scene whose start quote cannot be found keeps no offsets.</li>
 * <li>Non-narrative entries are not stored; they only bound the scenes around them.</li>
 * <li>A scene ends where its end quote ends; otherwise, or when that lies past the next located scene start,
 * at the next located scene start; otherwise at the end of the chunk.</li>
 * <li>A first scene marked {@code continuesPrevious} extends the last scene of the previous chunk, also into a new
 * chapter. It stays its own scene when the previous chunk reported none, or when more than
 * {@value #MAX_CONTINUATION_GAP} characters lie between them, so text the model skipped never joins a scene.</li>
 * </ul>
 * Characters are matched by canonical name or alias, case-insensitively. Names matching no character, or more
 * than one, are skipped.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SceneAssembler {

	private static final int MAX_CONTINUATION_GAP = 2000;

	private final SceneLocator sceneLocator;

	public List<BookScene> assemble(Long bookId, String text, List<BookChapter> chapters,
									List<ChunkSceneBatch> batches, List<BookCharacter> characters, MergedLocations locations) {
		var names = CharacterNameIndex.of(characters, character -> Stream.concat(
				Stream.of(character.getCanonicalName()), character.getAliases().stream().map(CharacterAlias::getAlias)));
		var scenes = new ArrayList<BookScene>();
		var previousBatchHasScenes = false;
		for (var batch : batches) {
			var locatedScenes = sceneLocator.locate(text, batch.chunk(), batch.scenes());
			for (var i = 0; i < locatedScenes.size(); i++) {
				var located = locatedScenes.get(i);
				var extracted = located.scene();
				if (!extracted.narrative()) {
					continue;
				}
				if (i == 0 && extracted.continuesPrevious() && previousBatchHasScenes
					&& adjoins(scenes.getLast(), startOf(batch, located))) {
					extend(scenes.getLast(), extracted, located.end(), names, locations);
					continue;
				}
				var start = located.start();
				var end = start.isPresent() ? located.end() : null;
				var scene = BookScene.builder()
						.bookId(bookId)
						.sceneIndex(scenes.size())
						.chapterId(ChapterLookup.chapterId(chapters, start, extracted.chapter()))
						.startOffset(start.map(TextSpan::start).orElse(null))
						.endOffset(end)
						.summary(nullToEmpty(extracted.summary()))
						.hasDialog(extracted.hasDialog())
						.locationQuote(blankToNull(extracted.locationQuote()))
						.timeOfDay(extracted.timeOfDay() == null ? TimeOfDay.UNKNOWN : extracted.timeOfDay())
						.timeMarker(blankToNull(extracted.timeMarker()))
						.timelineShift(extracted.timelineShift())
						.timelineNote(blankToNull(extracted.timelineNote()))
						.build();
				if (start.isEmpty()) {
					log.warn("Scene start not found in text: bookId={}, chunk={}, scene={}, quote={}", bookId,
							batch.chunk().index(), scene.getSceneIndex(), extracted.startQuote());
				}
				setLocation(scene, locations.find(extracted.location()));
				addPresences(scene, extracted.characters(), names);
				scenes.add(scene);
			}
			previousBatchHasScenes = batch.scenes().stream().anyMatch(ExtractedScene::narrative);
		}
		return scenes;
	}

	private static int startOf(ChunkSceneBatch batch, LocatedScene located) {
		return located.start().map(TextSpan::start).orElse(batch.chunk().startOffset());
	}

	/**
	 * Whether a continuation starting at {@code continuationStart} can join the scene; a scene without offsets has no
	 * gap to check.
	 */
	private static boolean adjoins(BookScene scene, int continuationStart) {
		if (scene.getEndOffset() == null || continuationStart - scene.getEndOffset() <= MAX_CONTINUATION_GAP) {
			return true;
		}
		log.warn("Scene continuation too far from its scene, kept on its own: bookId={}, scene={}, sceneEnd={}, "
				 + "continuationStart={}", scene.getBookId(), scene.getSceneIndex(), scene.getEndOffset(),
				continuationStart);
		return false;
	}

	private static void extend(BookScene scene, ExtractedScene continuation, int end,
							   CharacterNameIndex<BookCharacter> names, MergedLocations locations) {
		if (scene.getStartOffset() != null) {
			scene.setEndOffset(end);
		}
		var summary = nullToEmpty(continuation.summary());
		if (!summary.isEmpty()) {
			scene.setSummary(scene.getSummary().isEmpty() ? summary : scene.getSummary() + " " + summary);
		}
		scene.setHasDialog(scene.isHasDialog() || continuation.hasDialog());
		if (scene.getLocation() == null) {
			setLocation(scene, locations.find(continuation.location()));
		}
		if (scene.getLocationQuote() == null) {
			scene.setLocationQuote(blankToNull(continuation.locationQuote()));
		}
		addPresences(scene, continuation.characters(), names);
	}

	private static void setLocation(BookScene scene, BookLocation location) {
		scene.setLocation(location);
		var start = scene.getStartOffset();
		if (location != null && start != null
			&& (location.getFirstOffset() == null || start < location.getFirstOffset())) {
			location.setFirstOffset(start);
		}
	}

	private static void addPresences(BookScene scene, List<ScenePresence> presences,
									 CharacterNameIndex<BookCharacter> names) {
		for (var presence : presences) {
			if (presence.name() == null || presence.name().isBlank()) {
				continue;
			}
			var match = names.find(presence.name());
			if (match.isEmpty()) {
				log.warn("Scene character not resolved: bookId={}, scene={}, name={}, reason={}", scene.getBookId(),
						scene.getSceneIndex(), presence.name(), names.missReason(presence.name()));
				continue;
			}
			var character = match.get();
			scene.getCharacters().stream()
					.filter(existing -> existing.getCharacter() == character)
					.findFirst()
					.ifPresentOrElse(existing -> existing.setSpeaks(existing.isSpeaks() || presence.speaks()),
							() -> scene.addCharacter(SceneCharacter.builder()
									.character(character)
									.speaks(presence.speaks())
									.build()));
		}
	}

	private static String nullToEmpty(String value) {
		return value == null ? "" : value.strip();
	}

	private static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value.strip();
	}
}
