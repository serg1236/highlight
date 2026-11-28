package com.highlight.ai;

/**
 * Turns a character's cited observations into a short visual description for the image model.
 */
public interface PortraitDescriptionClient {

	ExtractionResponse<PortraitDescription> describe(PortraitDescriptionInput input);
}
