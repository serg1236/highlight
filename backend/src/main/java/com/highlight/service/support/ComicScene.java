package com.highlight.service.support;

import com.highlight.entity.CharacterSex;
import com.highlight.entity.TimeOfDay;

import java.util.List;

/**
 * Everything a comic job needs about its scene, loaded in one read transaction so it can be used from any thread.
 *
 * @param cast       characters present in the scene
 * @param characters every character of the book
 * @param setting    the book setting's prompt line; null before the setting exists
 */
public record ComicScene(Long sceneId, Long bookId, int sceneIndex, Integer startOffset, Integer endOffset,
						 String summary, String location, String locationDescription, TimeOfDay timeOfDay,
						 List<Member> cast, List<Member> characters, String setting) {

	public record Member(Long characterId, String name, List<String> aliases, CharacterSex sex, boolean speaks) {
	}
}
