package com.highlight.ai;

import com.highlight.entity.CharacterSex;
import com.highlight.entity.ObservationCategory;
import com.highlight.entity.Realism;

import java.util.List;

/**
 * What the book says about one character at one point of the story, plus the book's setting. Carries no names,
 * so none can reach the image prompt.
 *
 * @param setting null when the book has no setting
 */
public record PortraitDescriptionInput(
		CharacterSex sex,
		List<Trait> appearance,
		List<Trait> clothing,
		List<Trait> role,
		SettingSummary setting) {

	/**
	 * @param inferred true when the text implies the trait rather than stating it
	 * @param later    true when the book states the trait only after the point drawn, so it is a fallback for a
	 *                 category not observed yet and may describe a temporary state (an injury, stained clothes)
	 */
	public record Trait(ObservationCategory category, String description, boolean inferred, boolean later) {
	}

	public record SettingSummary(Realism realism, String period, String region, String clothingNorms,
								 String promptLine) {
	}
}
