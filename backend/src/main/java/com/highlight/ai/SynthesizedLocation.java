package com.highlight.ai;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

import java.util.List;

/**
 * One real place of the world synthesis. Places are referred to by the ids of the given location names, so the model
 * never repeats a name.
 */
public record SynthesizedLocation(
		@JsonPropertyDescription("Ids of every given location that is this place; the id with the clearest name first")
		List<Integer> ids,
		@JsonPropertyDescription("Visual description in English for an image prompt, combining the given "
								 + "descriptions with what is typical for the setting; at most 40 words")
		String visualDescription) {
}
