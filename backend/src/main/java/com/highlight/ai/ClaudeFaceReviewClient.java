package com.highlight.ai;

import com.highlight.ai.ClaudeStructuredCaller.CaptionedImage;
import com.highlight.config.ComicProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Claude implementation of the face review, on the panel review's model and effort. It sees only the two heads: with
 * the whole panel or a description of the character the model excuses another face that fits the description.
 */
@Component
@RequiredArgsConstructor
public class ClaudeFaceReviewClient implements FaceReviewClient {

	static final String REVIEW_PROMPT = """
			You check that a comic keeps a character recognisable. Image 1 is the head of the character's reference; \
			image 2 is the head drawn in a panel. Both are cropped and enlarged, and both are meant to be the same \
			character at the same time, drawn in the same style. List the lasting differences first, then give the \
			verdict from them. Expression, head angle, lighting, sharpness, colour tint, \
			headwear, clothing, dirt and frost are no differences; they are checked elsewhere. A trait \
			the expression alone could not cause is a difference, even when the expression goes with it. Answer UNCLEAR \
			when an image shows no face or only a small part of one.
			""";

	static final String REQUEST = "Compare the two heads.";

	private final ClaudeStructuredCaller caller;

	private final ComicProperties properties;

	@Override
	public ExtractionResponse<FaceReview> review(CaptionedImage reference, CaptionedImage drawn) {
		var review = properties.review();
		var response = caller.callWithImages(review.model(), REVIEW_PROMPT, List.of(reference, drawn), REQUEST,
				FaceReview.class, review.effort());
		if (response.result().verdict() == null || response.result().differences() == null) {
			throw new ExtractionException("Model returned an incomplete face review");
		}
		return response;
	}
}
