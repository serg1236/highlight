package com.highlight.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * A speech bubble the reader placed on a panel image, for one dialog line. Geometry is in fractions (0-1) of the
 * image from its top-left corner.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BubbleDto {

	private int lineIndex;

	@NotBlank
	@Size(max = 2000)
	private String text;

	/**
	 * Left edge of the body.
	 */
	@NotNull
	@DecimalMin("0")
	@DecimalMax("1")
	private Double x;

	/**
	 * Top edge of the body.
	 */
	@NotNull
	@DecimalMin("0")
	@DecimalMax("1")
	private Double y;

	/**
	 * Body width; without a height it is the maximum width the text wraps to.
	 */
	@NotNull
	@DecimalMin(value = "0", inclusive = false)
	@DecimalMax("1")
	private Double width;

	/**
	 * Minimum body height; null until the reader resizes the bubble.
	 */
	@DecimalMin(value = "0", inclusive = false)
	@DecimalMax("1")
	private Double height;

	@NotNull
	@DecimalMin("0")
	@DecimalMax("1")
	private Double tailX;

	@NotNull
	@DecimalMin("0")
	@DecimalMax("1")
	private Double tailY;

	/**
	 * Seed of the hand-drawn wobble of the outline.
	 */
	@NotNull
	private Double seed;
}
