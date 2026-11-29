package com.highlight.dto;

import com.highlight.entity.ComicStatus;
import com.highlight.entity.ImageStatus;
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

	private String backgroundDescription;

	/**
	 * Where the fixed objects of the location are, which every panel keeps; null when the script gave none.
	 */
	private String roomLayout;

	private ImageStatus backgroundStatus;

	/**
	 * Path of the background image; null until it is READY.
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
