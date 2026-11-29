package com.highlight.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * The largest low-detail rectangle of a panel image, where speech bubbles can go: fractions (0-1) of the image's
 * width and height, from its top-left corner.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BubbleAreaDto {

	private double x;

	private double y;

	private double width;

	private double height;
}
