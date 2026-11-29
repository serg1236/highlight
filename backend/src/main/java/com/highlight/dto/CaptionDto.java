package com.highlight.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * The reader's text of one dialog line shown in the caption strip of a panel image without a bubble area.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CaptionDto {

	private int lineIndex;

	@NotBlank
	@Size(max = 2000)
	private String text;
}
