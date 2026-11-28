package com.highlight.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ComicPanelCharacterDto {

	/**
	 * A, B or C; the composition refers to the character by it.
	 */
	private String label;

	private String name;

	/**
	 * Null when the name matches no character of the book.
	 */
	private Long characterId;

	/**
	 * Reference portrait the panel was drawn with; null when there was none.
	 */
	private Long portraitId;

	private String pose;
}
