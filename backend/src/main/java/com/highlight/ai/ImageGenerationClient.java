package com.highlight.ai;

import java.util.List;

/**
 * Image model calls used for character portraits and comic panels.
 */
public interface ImageGenerationClient {

	/**
	 * Draws a new image from text only, in the configured portrait aspect ratio.
	 *
	 * @throws ImageGenerationException when the model blocks the prompt or returns no image
	 */
	GeneratedImage generate(String prompt);

	/**
	 * Draws a new image by editing {@code source} as the prompt says, in the configured portrait aspect ratio.
	 *
	 * @throws ImageGenerationException when the model blocks the prompt or returns no image
	 */
	GeneratedImage edit(String prompt, SourceImage source);

	/**
	 * Draws a new image from the prompt and the reference images, which are sent in order before the prompt so it
	 * can refer to them as image 1, image 2 and so on.
	 *
	 * @param aspectRatio such as {@code 16:9}
	 * @throws ImageGenerationException when the model blocks the prompt or returns no image
	 */
	GeneratedImage generate(String prompt, List<SourceImage> references, String aspectRatio);

	/**
	 * Model name recorded on every generated image.
	 */
	String model();

	/**
	 * An image given to the model to edit or to use as a reference.
	 */
	record SourceImage(byte[] bytes, String mimeType) {
	}
}
