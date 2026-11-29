package com.highlight.dto;

import com.highlight.entity.ComicStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ComicDto {

	private Long id;

	private Long bookId;

	private Long sceneId;

	private String userPrompt;

	private Integer requestedPanelCount;

	private String selectionReason;

	private ComicStatus status;

	private String scriptModel;

	private String imageModel;

	/**
	 * The comic this one was redrawn from; null for a comic with its own script.
	 */
	private Long sourceComicId;

	/**
	 * The places the panels play in, in index order; null in comic lists.
	 */
	private List<ComicLocationDto> locations;

	/**
	 * The empty plates, one per view the panels need, primaries first.
	 */
	private List<ComicBackgroundDto> backgrounds;

	/**
	 * Path of the primary plate of the first location; null until it is READY.
	 */
	private String backgroundUrl;

	private long inputTokens;

	private long outputTokens;

	private BigDecimal costUsd;

	private BigDecimal imageCostUsd;

	private String errorMessage;

	/**
	 * Panels in reading order; null in comic lists.
	 */
	private List<ComicPanelDto> panels;

	private Instant createdAt;

	private Instant updatedAt;
}
