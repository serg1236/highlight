package com.highlight.service.support;

import com.highlight.ai.SceneOption;
import com.highlight.entity.*;
import com.highlight.exception.ResourceNotFoundException;
import com.highlight.repository.BookCharacterRepository;
import com.highlight.repository.BookSceneRepository;
import com.highlight.repository.BookSettingRepository;
import com.highlight.service.support.ComicScene.Member;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Loads scenes with their location and characters in one read transaction, for the comic request and its job.
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ComicSceneLoader {

	private final BookSceneRepository sceneRepository;

	private final BookCharacterRepository characterRepository;

	private final BookSettingRepository settingRepository;

	/**
	 * Every scene of the book in reading order, as the scene selection lists them.
	 */
	public List<SceneOption> sceneOptions(Long bookId) {
		return sceneRepository.findAllByBookIdOrderBySceneIndex(bookId).stream()
				.map(ComicSceneLoader::toOption)
				.toList();
	}

	/**
	 * @throws ResourceNotFoundException when the scene does not exist
	 */
	public ComicScene load(Long sceneId) {
		var scene = sceneRepository.findById(sceneId)
				.orElseThrow(() -> new ResourceNotFoundException("Scene " + sceneId + " not found"));
		return toComicScene(scene);
	}

	private ComicScene toComicScene(BookScene scene) {
		var location = scene.getLocation();
		var cast = scene.getCharacters().stream()
				.map(presence -> member(presence.getCharacter(), presence.isSpeaks()))
				.toList();
		var characters = characterRepository.findAllByBookIdOrderByFirstOffsetAscIdAsc(scene.getBookId()).stream()
				.map(character -> member(character, false))
				.toList();
		var setting = settingRepository.findById(scene.getBookId()).map(BookSetting::getPromptLine).orElse(null);
		return new ComicScene(scene.getId(), scene.getBookId(), scene.getSceneIndex(), scene.getStartOffset(),
				scene.getEndOffset(), scene.getSummary(), location == null ? null : location.getName(),
				location == null ? null : location.getVisualDescription(), scene.getTimeOfDay(), cast, characters,
				setting);
	}

	private static Member member(BookCharacter character, boolean speaks) {
		return new Member(character.getId(), character.getCanonicalName(),
				character.getAliases().stream().map(CharacterAlias::getAlias).toList(), character.getSex(), speaks);
	}

	private static SceneOption toOption(BookScene scene) {
		var characters = scene.getCharacters().stream()
				.map(presence -> presence.getCharacter().getCanonicalName())
				.toList();
		var speakers = scene.getCharacters().stream()
				.filter(SceneCharacter::isSpeaks)
				.map(presence -> presence.getCharacter().getCanonicalName())
				.toList();
		return new SceneOption(scene.getId(), scene.getSceneIndex(), scene.getLocation() == null ? null
				: scene.getLocation().getName(), scene.getTimeOfDay(), characters, speakers, scene.getSummary());
	}
}
