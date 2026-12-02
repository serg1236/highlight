package com.highlight.voice.ai;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

import java.util.List;

/**
 * Structured output of the voice search planning call.
 */
public record VoiceSearchPlan(
		@JsonPropertyDescription("One entry per character of the input")
		List<CharacterSearches> characters) {

	public record CharacterSearches(
			@JsonPropertyDescription("The character's id from the input")
			long characterId,
			@JsonPropertyDescription("1 to 3 library searches, most specific first")
			List<Search> searches) {
	}

	public record Search(
			@JsonPropertyDescription("1 or 2 English words a voice description would contain, e.g. 'raspy' or "
									 + "'storyteller'; no names")
			String search,
			@JsonPropertyDescription("male, female or neutral; empty string to not filter")
			String gender,
			@JsonPropertyDescription("young, middle_aged or old; empty string to not filter")
			String age,
			@JsonPropertyDescription("Lowercase English accent such as british or scottish, only when the user asks "
									 + "for an accent; otherwise empty string")
			String accent) {
	}
}
