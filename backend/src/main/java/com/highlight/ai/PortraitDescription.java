package com.highlight.ai;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

import java.util.List;

/**
 * Structured output of the portrait description call.
 */
public record PortraitDescription(
		@JsonPropertyDescription("At most 80 words of English: age, build, face, hair, eyes, skin, then clothing "
								 + "from head to feet with colours. No names, no art style, no background")
		String visualDescription,
		@JsonPropertyDescription("Each detail of visualDescription that no observation states, e.g. 'grey wool "
								 + "coat'")
		List<String> inventedTraits) {
}
