package com.highlight.dto;

import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Regenerates a panel, optionally with an extra instruction such as "make it rain".
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PanelImageRequest {

	@Size(max = 500)
	private String prompt;
}
