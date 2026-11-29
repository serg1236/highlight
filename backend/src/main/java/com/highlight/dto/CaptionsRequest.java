package com.highlight.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Every caption line of a panel image without a bubble area; replaces the captions saved before.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CaptionsRequest {

	@NotNull
	private List<@Valid @NotNull CaptionDto> captions;
}
