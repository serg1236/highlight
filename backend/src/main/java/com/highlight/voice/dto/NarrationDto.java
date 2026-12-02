package com.highlight.voice.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NarrationDto {

	private Long comicId;

	private NarrationStatus status;

	/**
	 * Speech cost of the comic's current clips, in USD.
	 */
	private BigDecimal costUsd;

	/**
	 * Segments in playback order: per panel, its narration first, then its dialog lines.
	 */
	private List<NarrationSegmentDto> segments;
}
