package com.highlight.ai;

import java.util.List;

/**
 * Writes the panel-by-panel script of a comic from one scene.
 */
public interface ComicScriptClient {

	/**
	 * @throws ExtractionException when the model refuses, or the script has no background or a wrong panel count
	 */
	ExtractionResponse<ComicScript> write(ComicScriptInput input);

	/**
	 * Writes the script again with the problems of its review fixed.
	 *
	 * @param input  what the script was written from
	 * @param issues what to fix, as the script review reported it
	 * @throws ExtractionException as {@link #write}
	 */
	ExtractionResponse<ComicScript> revise(ComicScriptInput input, ComicScript script,
										   List<ScriptReview.Issue> issues);

	/**
	 * Model name recorded on the comic.
	 */
	String model();
}
