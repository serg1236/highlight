package com.highlight.service.support;

import com.highlight.entity.BookCharacter;
import com.highlight.entity.BookScene;
import com.highlight.exception.ResourceNotFoundException;
import com.highlight.repository.BookCharacterRepository;
import com.highlight.repository.BookSceneRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Loads characters with their observations and scene statistics in one read transaction, so portrait jobs can
 * work on them from any thread.
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PortraitSubjectLoader {

	private final BookCharacterRepository characterRepository;

	private final BookSceneRepository sceneRepository;

	public List<PortraitSubject> loadBook(Long bookId) {
		var scenes = sceneRepository.findAllByBookIdOrderBySceneIndex(bookId);
		var stats = sceneStats(scenes);
		var boundaries = SceneBoundaries.of(scenes);
		return characterRepository.findAllByBookIdOrderByFirstOffsetAscIdAsc(bookId).stream()
				.map(character -> toSubject(character, stats, boundaries))
				.toList();
	}

	/**
	 * @throws ResourceNotFoundException when the character does not exist
	 */
	public PortraitSubject load(Long characterId) {
		var character = characterRepository.findById(characterId)
				.orElseThrow(() -> new ResourceNotFoundException("Character " + characterId + " not found"));
		var scenes = sceneRepository.findAllByBookIdOrderBySceneIndex(character.getBookId());
		return toSubject(character, sceneStats(scenes), SceneBoundaries.of(scenes));
	}

	private static Map<Long, SceneStats> sceneStats(List<BookScene> scenes) {
		var stats = new HashMap<Long, SceneStats>();
		for (var scene : scenes) {
			for (var presence : scene.getCharacters()) {
				var current = stats.getOrDefault(presence.getCharacter().getId(), SceneStats.NONE);
				stats.put(presence.getCharacter().getId(), current.add(scene, presence.isSpeaks()));
			}
		}
		return stats;
	}

	private static PortraitSubject toSubject(BookCharacter character, Map<Long, SceneStats> stats,
											 SceneBoundaries scenes) {
		var characterStats = stats.getOrDefault(character.getId(), SceneStats.NONE);
		var baseOffset = Objects.requireNonNullElse(characterStats.firstSceneEnd(),
				Objects.requireNonNullElse(character.getFirstOffset(), 0));
		return new PortraitSubject(character.getId(), character.getBookId(), character.getSex(),
				List.copyOf(character.getObservations()), baseOffset, characterStats.scenes(),
				characterStats.speakingScenes(), scenes);
	}

	/**
	 * @param firstSceneEnd end of the first scene (its start when the end is unknown); null before any scene
	 */
	private record SceneStats(int scenes, int speakingScenes, Integer firstSceneEnd) {

		static final SceneStats NONE = new SceneStats(0, 0, null);

		SceneStats add(BookScene scene, boolean speaks) {
			var sceneEnd = scene.getEndOffset() != null ? scene.getEndOffset() : scene.getStartOffset();
			return new SceneStats(scenes + 1, speakingScenes + (speaks ? 1 : 0),
					firstSceneEnd != null ? firstSceneEnd : sceneEnd);
		}
	}
}
