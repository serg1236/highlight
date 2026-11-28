package com.highlight.ai;

/**
 * Image model calls used for character portraits.
 */
public interface ImageGenerationClient {

	/**
	 * Draws a new image from text only.
	 *
	 * @throws ImageGenerationException when the model blocks the prompt or returns no image
	 */
	GeneratedImage generate(String prompt);

	/**
	 * Draws a new image by editing {@code source} as the prompt says.
	 *
	 * @throws ImageGenerationException when the model blocks the prompt or returns no image
	 */
	GeneratedImage edit(String prompt, SourceImage source);

	/**
	 * Model name recorded on every generated portrait.
	 */
	String model();

	/**
	 * An image given to the model to edit.
	 */
	record SourceImage(byte[] bytes, String mimeType) {
	}
}
