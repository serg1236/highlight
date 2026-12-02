package com.highlight.ai;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

import java.util.List;

/**
 * Structured output of one scene extraction call.
 */
public record ChunkScenes(
		@JsonPropertyDescription("Every scene of the excerpt and every non-narrative passage, in reading order, up to "
								 + "the excerpt's last line; a new scene at every change of place, time or people; a chapter break alone "
								 + "does not end a scene")
		List<ExtractedScene> scenes,
		@JsonPropertyDescription("At most 8 of the strongest clues about when and where the story is set")
		List<ExtractedSettingClue> settingClues) {
}
