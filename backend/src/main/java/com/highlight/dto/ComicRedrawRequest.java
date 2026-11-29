package com.highlight.dto;

import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Optional body of a comic redraw.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ComicRedrawRequest {

	/**
	 * One of {@code highlight.comic.image.models}; null draws with the configured default.
	 */
	@Size(max = 100)
	private String imageModel;
}
