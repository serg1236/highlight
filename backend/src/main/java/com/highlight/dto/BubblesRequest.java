package com.highlight.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Every bubble of a panel image, one per dialog line; replaces the bubbles saved before.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BubblesRequest {

	@NotNull
	private List<@Valid @NotNull BubbleDto> bubbles;
}
