package com.highlight.service.support;

import com.highlight.entity.CharacterObservation;
import com.highlight.entity.CharacterSex;

import java.util.List;

/**
 * A character as the portrait pipeline sees it, loaded in one read transaction.
 *
 * @param observations       all observations, detached but fully loaded
 * @param baseOffset         the story offset the base portrait shows: the end of the character's first scene, else
 *                           their first observation, else 0
 * @param sceneCount         scenes the character is present in
 * @param speakingSceneCount scenes the character speaks in
 * @param scenes             the book's scene ends, which decide when temporary observations expire
 */
public record PortraitSubject(
		Long characterId,
		Long bookId,
		CharacterSex sex,
		List<CharacterObservation> observations,
		int baseOffset,
		int sceneCount,
		int speakingSceneCount,
		SceneBoundaries scenes) {
}
