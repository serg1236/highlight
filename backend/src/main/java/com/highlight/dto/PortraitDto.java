package com.highlight.dto;

import com.highlight.entity.PortraitKind;
import com.highlight.entity.PortraitStatus;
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
public class PortraitDto {

	private Long id;

	private Long characterId;

	private PortraitKind kind;

	private PortraitStatus status;

	/**
	 * 0 for the base portrait; otherwise the story offset from which this look applies.
	 */
	private int storyOffset;

	private int version;

	private Long parentId;

	private String description;

	private String userPrompt;

	private boolean invented;

	private String model;

	private BigDecimal costUsd;

	private String errorMessage;

	/**
	 * Path of the image endpoint; null until the portrait is READY.
	 */
	private String imageUrl;

	private Instant createdAt;

	private Instant updatedAt;
}
