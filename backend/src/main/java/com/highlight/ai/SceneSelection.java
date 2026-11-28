package com.highlight.ai;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

import java.util.List;

/**
 * Structured output of the scene selection call.
 */
public record SceneSelection(
		@JsonPropertyDescription("False when no scene in the list fits the request")
		boolean matched,
		@JsonPropertyDescription("Number (#) of the best scene; 0 when matched is false")
		int sceneIndex,
		@JsonPropertyDescription("Why the scene fits, in English, one sentence; or why none fits")
		String reason,
		@JsonPropertyDescription("Up to 2 other scenes that could also be meant, best first; empty when none")
		List<Alternative> alternatives) {

	public record Alternative(
			@JsonPropertyDescription("Number (#) of the scene")
			int sceneIndex,
			@JsonPropertyDescription("Why it could fit, in English, one sentence")
			String reason) {
	}
}
