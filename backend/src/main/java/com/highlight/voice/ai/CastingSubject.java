package com.highlight.voice.ai;

import com.highlight.entity.CharacterSex;

import java.util.List;

/**
 * One character to find a voice for, with what the book says about them.
 *
 * @param appearance   descriptions of the character's appearance (age, build, ...)
 * @param role         descriptions of the character's role (occupation, social standing, ...)
 * @param sampleLines  lines the character says, to hear their manner of speech; may be empty
 * @param prompt       the user's wish for the voice; null when the voice is chosen from the book alone
 */
public record CastingSubject(
		Long characterId,
		String name,
		List<String> aliases,
		CharacterSex sex,
		List<String> appearance,
		List<String> role,
		List<String> sampleLines,
		String prompt) {
}
