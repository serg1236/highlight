package com.highlight.ai;

import java.util.List;

/**
 * Image model calls used for character portraits and comic panels. Calls without a model use the configured one
 * ({@link #model()}); comics pass their own model, which may differ.
 */
public interface ImageGenerationClient {

	/**
	 * Draws a new image from text only, in the configured portrait aspect ratio.
	 *
	 * @throws ImageGenerationException when the model blocks the prompt or returns no image
	 */
	default GeneratedImage generate(String prompt) {
		return generateWith(model(), prompt);
	}

	/**
	 * Draws a new image by editing {@code source} as the prompt says, in the configured portrait aspect ratio.
	 *
	 * @throws ImageGenerationException when the model blocks the prompt or returns no image
	 */
	default GeneratedImage edit(String prompt, SourceImage source) {
		return editWith(model(), prompt, source);
	}

	/**
	 * Draws a new image from the prompt and the reference images, which are sent in order before the prompt so it
	 * can refer to them as image 1, image 2 and so on.
	 *
	 * @param aspectRatio such as {@code 16:9}
	 * @throws ImageGenerationException when the model blocks the prompt or returns no image
	 */
	default GeneratedImage generate(String prompt, List<SourceImage> references, String aspectRatio) {
		return generateWith(model(), prompt, references, aspectRatio);
	}

	/**
	 * {@link #generate(String)} on the given model.
	 */
	GeneratedImage generateWith(String model, String prompt);

	/**
	 * {@link #edit(String, SourceImage)} on the given model.
	 */
	GeneratedImage editWith(String model, String prompt, SourceImage source);

	/**
	 * {@link #generate(String, List, String)} on the given model.
	 */
	GeneratedImage generateWith(String model, String prompt, List<SourceImage> references, String aspectRatio);

	/**
	 * The configured model, recorded on every image drawn without an explicit model.
	 */
	String model();

	/**
	 * An image given to the model to edit or to use as a reference.
	 */
	record SourceImage(byte[] bytes, String mimeType) {
	}
}
