package com.highlight.dto;

import com.highlight.entity.ImageStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ComicPanelImageDto {

	private Long id;

	private Long panelId;

	private int version;

	private ImageStatus status;

	private String userPrompt;

	private String model;

	private BigDecimal costUsd;

	private String errorMessage;

	/**
	 * Review score (0-100) of the kept drawing; null when the panel was not reviewed.
	 */
	private Integer reviewScore;

	/**
	 * Drawings made for this image; only the best-scored one is kept.
	 */
	private int attempts;

	/**
	 * Path of the image endpoint; null until the image is READY.
	 */
	private String imageUrl;

	/**
	 * Where speech bubbles can go; null when the image is not READY or has no low-detail area.
	 */
	private BubbleAreaDto bubbleArea;

	private Instant createdAt;

	private Instant updatedAt;
}
