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
	 * Path of the image endpoint; null until the image is READY.
	 */
	private String imageUrl;

	private Instant createdAt;

	private Instant updatedAt;
}
