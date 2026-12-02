package com.highlight.ai;

import com.highlight.ai.ClaudeStructuredCaller.CaptionedImage;

/**
 * Judges whether two close-ups of heads show one character.
 */
public interface FaceReviewClient {

	/**
	 * @param reference the head of the character's reference image, captioned as image 1
	 * @param drawn     the head drawn in the panel, captioned as image 2
	 * @throws ExtractionException when the model refuses or returns an invalid review
	 */
	ExtractionResponse<FaceReview> review(CaptionedImage reference, CaptionedImage drawn);
}
