package com.highlight.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PortraitEditRequest {

	/**
	 * What to change, e.g. "give her a straw bonnet".
	 */
	@NotBlank
	@Size(max = 500)
	private String prompt;
}
