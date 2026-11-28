package com.highlight.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * A scene the selection picked or proposed for a prompt, with the reason.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SceneChoiceDto {

	private Long sceneId;

	private int sceneIndex;

	private String summary;

	private String reason;
}
