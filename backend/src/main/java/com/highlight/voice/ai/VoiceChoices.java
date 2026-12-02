package com.highlight.voice.ai;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

import java.util.List;

/**
 * Structured output of the voice choice call.
 */
public record VoiceChoices(
		@JsonPropertyDescription("One entry per character of the input")
		List<Choice> choices) {

	public record Choice(
			@JsonPropertyDescription("The character's id from the input")
			long characterId,
			@JsonPropertyDescription("voice_id of the chosen voice, copied exactly from that character's candidates")
			String voiceId,
			@JsonPropertyDescription("Why this voice fits the character, in English, one sentence")
			String reason,
			@JsonPropertyDescription("The character introducing themselves in the book's language, like 'Hi! My "
									 + "name is <full name>.', with the name inflected correctly")
			String greeting) {
	}
}
