package com.highlight.ai;

import com.highlight.config.ComicProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.stream.Collectors;

/**
 * Claude implementation of the panel review, on the review model with vision, structured outputs and server-side
 * refusal fallbacks, because a panel may show violence the safety classifiers decline.
 */
@Component
@RequiredArgsConstructor
public class ClaudePanelReviewClient implements PanelReviewClient {

	static final String REVIEW_PROMPT = """
			You review one drawn comic panel. Image 1 is the panel; the other images are the references it was drawn \
			from, as their captions say. You get a checklist of what the panel must show.

			- Answer every checklist item, in order, with its id. pass is true when the panel shows it; judge only \
			what is visible and ignore small differences in colour, line or style.
			- severity of a failed item: CRITICAL for a wrong, missing or extra person, clothing that contradicts the \
			look, any text or letters, a border, frame or plain band, or a malformed face, hand or body; MAJOR for a \
			missing prop or feature, an object on the wrong wall, or a wrong action or pose; MINOR for anything else. \
			A passed item is MINOR.
			- note: what is wrong, in a few words.
			- score: how well the panel matches the whole checklist, 0 to 100.
			- repair: when the most important failure can be fixed by editing the image (clothing, a prop, a feature, \
			removing text, a frame, an object or an extra person), one instruction for that edit, naming what to \
			change and into what, without image numbers. Empty when nothing failed or the panel must be drawn again: \
			wrong people, wrong action or composition, or several critical failures.
			""";

	private final ClaudeStructuredCaller caller;

	private final ComicProperties properties;

	@Override
	public ExtractionResponse<PanelReview> review(PanelReviewInput input) {
		var images = new ArrayList<ClaudeStructuredCaller.CaptionedImage>();
		images.add(input.panel());
		images.addAll(input.references());
		var review = properties.review();
		var response = caller.callWithImages(review.model(), REVIEW_PROMPT, images, checklist(input),
				PanelReview.class, review.effort());
		validate(response.result());
		return response;
	}

	private static String checklist(PanelReviewInput input) {
		return "Checklist:\n" + input.checklist().stream()
				.map(item -> "- " + item.id() + ": " + item.text())
				.collect(Collectors.joining("\n"));
	}

	private static void validate(PanelReview review) {
		if (review.checks() == null || review.checks().isEmpty()) {
			throw new ExtractionException("Model returned a panel review without checks");
		}
		if (review.score() < 0 || review.score() > 100) {
			throw new ExtractionException("Model returned a panel review score of " + review.score());
		}
	}
}
