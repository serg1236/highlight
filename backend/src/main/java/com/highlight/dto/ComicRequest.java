package com.highlight.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * A comic of the scene {@code sceneId}, or of the scene the {@code prompt} means. With both, the prompt guides the
 * script, for example to adapt only part of the scene.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ComicRequest {

	private Long sceneId;

	/**
	 * What to draw, e.g. "first meeting of Elizabeth and Darcy".
	 */
	@Size(max = 500)
	private String prompt;

	/**
	 * Number of panels; null lets the script choose between 2 and 10.
	 */
	@Min(2)
	@Max(10)
	private Integer panelCount;

	@JsonIgnore
	@AssertTrue(message = "sceneId or prompt is required")
	public boolean isSceneOrPrompt() {
		return sceneId != null || (prompt != null && !prompt.isBlank());
	}
}
