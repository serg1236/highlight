package com.highlight.ai;

/**
 * Writes the panel-by-panel script of a comic from one scene.
 */
public interface ComicScriptClient {

	/**
	 * @throws ExtractionException when the model refuses, or the script has no background or a wrong panel count
	 */
	ExtractionResponse<ComicScript> write(ComicScriptInput input);

	/**
	 * Model name recorded on the comic.
	 */
	String model();
}
