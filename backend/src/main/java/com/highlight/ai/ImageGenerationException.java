package com.highlight.ai;

/**
 * The image call finished but produced no image (blocked prompt, safety stop, text-only answer).
 */
public class ImageGenerationException extends RuntimeException {

	public ImageGenerationException(String message) {
		super(message);
	}
}
