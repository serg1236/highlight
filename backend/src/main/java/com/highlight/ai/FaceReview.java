package com.highlight.ai;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

import java.util.List;

/**
 * Structured output of a face review. The SDK sends the fields in alphabetical order, so the model lists the
 * differences before it gives the verdict; a renamed field must keep them first.
 */
public record FaceReview(
		@JsonPropertyDescription("Every lasting difference between the two heads, each in a few words. Compare face "
								 + "shape, forehead, hair (colour, length, style), eyebrows, eyes, nose, mouth, jaw, skin, "
								 + "apparent age and facial hair. Empty when there is none")
		List<String> differences,
		@JsonPropertyDescription("SAME: a reader takes both for one character. DRIFTED: one character with a lasting "
								 + "trait off. DIFFERENT: a reader would take the panel's person for someone else or for "
								 + "another age. UNCLEAR: one of the images shows no face to compare")
		Verdict verdict) {

	public enum Verdict {
		SAME,
		DRIFTED,
		DIFFERENT,
		UNCLEAR
	}
}
