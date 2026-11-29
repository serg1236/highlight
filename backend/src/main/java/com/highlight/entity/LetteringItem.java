package com.highlight.entity;

/**
 * The reader's lettering of one dialog line on a panel image: a speech bubble, or a caption when the image has no
 * bubble area. Geometry is in fractions (0-1) of the image from its top-left corner and is null for a caption.
 *
 * @param x      left edge of the bubble body
 * @param y      top edge of the bubble body
 * @param width  body width; without a height it is the maximum width the text wraps to
 * @param height minimum body height; null until the reader resizes the bubble
 * @param tailX  tip of the tail
 * @param tailY  tip of the tail
 * @param seed   seed of the hand-drawn wobble of the outline
 */
public record LetteringItem(int lineIndex, String text, Double x, Double y, Double width, Double height,
							Double tailX, Double tailY, Double seed) {

	public static LetteringItem caption(int lineIndex, String text) {
		return new LetteringItem(lineIndex, text, null, null, null, null, null, null, null);
	}
}
