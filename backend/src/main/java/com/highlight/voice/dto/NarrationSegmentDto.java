package com.highlight.voice.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * One spoken segment of a comic, in playback order.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NarrationSegmentDto {

	/**
	 * The segment's clip; null while it has none.
	 */
	private Long clipId;

	private Long panelId;

	private int panelIndex;

	/**
	 * Dialog line the segment speaks; null for the panel's narration.
	 */
	private Integer lineIndex;

	private SegmentKind kind;

	private String speakerName;

	private SegmentStatus status;

	/**
	 * Audio of the last generated clip; null unless the status is READY or STALE.
	 */
	private String audioUrl;

	private Integer durationMs;
}
