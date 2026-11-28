package com.highlight.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * A queued comic. {@code scene} and {@code alternatives} are set when the scene was picked from a prompt; retry with
 * an alternative's {@code sceneId} when the pick is wrong.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ComicCreatedDto {

	private ComicDto comic;

	private SceneChoiceDto scene;

	private List<SceneChoiceDto> alternatives;
}
