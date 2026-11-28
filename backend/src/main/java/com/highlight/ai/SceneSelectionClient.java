package com.highlight.ai;

import java.util.List;

/**
 * Picks the scene of a book that a free-text request means, such as "the first meeting of A and B".
 */
public interface SceneSelectionClient {

	/**
	 * @param scenes every scene of the book in reading order
	 */
	ExtractionResponse<SceneSelection> select(String request, List<SceneOption> scenes);
}
