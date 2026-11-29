package com.highlight.dto;

import com.highlight.entity.CameraFacing;
import com.highlight.entity.ImageStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * An empty plate of one comic location seen from one side.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ComicBackgroundDto {

	private Long id;

	private int locationIndex;

	private CameraFacing facing;

	/**
	 * The primary plate this one was drawn from; null for a primary plate.
	 */
	private Long sourceBackgroundId;

	private ImageStatus status;

	private String model;

	private BigDecimal costUsd;

	private String errorMessage;

	/**
	 * Path of the image; null until it is READY.
	 */
	private String imageUrl;
}
