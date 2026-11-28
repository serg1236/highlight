package com.highlight.ai;

import com.highlight.entity.TimeOfDay;

import java.util.List;

/**
 * One line of the scene list the selection call picks from. {@code sceneId} is not sent to the model.
 *
 * @param characters canonical names of the characters present
 * @param speakers   the subset of {@code characters} who speak
 */
public record SceneOption(Long sceneId, int sceneIndex, String location, TimeOfDay timeOfDay, List<String> characters,
						  List<String> speakers, String summary) {
}
