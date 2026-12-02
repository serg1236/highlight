package com.highlight.service.support;

import com.highlight.ai.ExtractedScene;
import com.highlight.ai.ExtractedSettingClue;
import com.highlight.ai.TokenUsage;

import java.util.List;

/**
 * What the calls for one chunk reported together.
 *
 * @param usage          tokens of all calls of the chunk
 * @param uncoveredChars characters in gaps that remain after the missing text was asked for again
 */
public record SceneExtraction(List<ExtractedScene> scenes, List<ExtractedSettingClue> settingClues, TokenUsage usage,
							  int uncoveredChars) {
}
