package com.highlight.ai;

/**
 * Judges a drawn comic panel against what it must show.
 */
public interface PanelReviewClient {

	/**
	 * @throws ExtractionException when the model refuses or returns an invalid review
	 */
	ExtractionResponse<PanelReview> review(PanelReviewInput input);
}
