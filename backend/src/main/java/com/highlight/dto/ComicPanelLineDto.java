package com.highlight.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ComicPanelLineDto {

	private int lineIndex;

	private Long speakerCharacterId;

	private String speakerName;

	private String text;

	/**
	 * Location of the line in the book text; null when it could not be found.
	 */
	private Integer startOffset;

	private Integer endOffset;

	/**
	 * English audio directions for how the line is said; null for a neutral delivery.
	 */
	private String delivery;
}
