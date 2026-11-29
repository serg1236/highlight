package com.highlight.ai;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.highlight.entity.ObservationCategory;
import com.highlight.entity.ObservationKind;

public record ExtractedObservation(
		ObservationKind kind,
		@JsonPropertyDescription("APPEARANCE: HAIR, EYES, FACE, SKIN, BUILD, HEIGHT, AGE, MARKS, OTHER. "
								 + "CLOTHING: OUTFIT, TOP, BOTTOM, OUTERWEAR, FOOTWEAR, HEADWEAR, ACCESSORY. "
								 + "ROLE: OCCUPATION, SOCIAL_CLASS (at most one of each per person per excerpt)")
		ObservationCategory category,
		@JsonPropertyDescription("Short normalized phrase, always in English regardless of the quote's language, "
								 + "e.g. 'long auburn hair'")
		String description,
		@JsonPropertyDescription("One contiguous span of the excerpt copied character for character: same word "
								 + "forms, no added, dropped or reordered words, no '...'")
		String quote,
		@JsonPropertyDescription("Number from the nearest preceding [[CHAPTER n: ...]] marker")
		int chapter,
		@JsonPropertyDescription("True only when the text says the appearance, clothing or role changed, "
								 + "including every garment put on or taken off")
		boolean explicitChange,
		@JsonPropertyDescription("True when the quote implies the fact rather than stating it; only for AGE and ROLE")
		boolean inferred,
		@JsonPropertyDescription("True for a passing state that will not last beyond the scene, such as an injury, "
								 + "bruise, blood, dirt, or wet, stained or torn clothes; false for scars, tattoos, "
								 + "glasses and ordinary clothing")
		boolean temporary) {
}
