package com.highlight.ai;

/**
 * Checks that the dialog of a comic script reads as a conversation.
 */
public interface ScriptReviewClient {

	ExtractionResponse<ScriptReview> review(ScriptReviewInput input);
}
