package com.highlight.voice.service.support;

import java.util.List;

/**
 * A character to choose a voice for.
 *
 * @param prompt         the user's wish for the voice; null to choose from the book alone
 * @param sampleLines    lines the character says, to hear their manner of speech; may be empty
 * @param replaceCurrent true to replace the character's voice with a different one; false leaves a character that
 *                       already has a voice as it is
 */
public record CastingRequest(Long characterId, String prompt, List<String> sampleLines, boolean replaceCurrent) {
}
