package com.highlight.ai;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.highlight.entity.PanelAspect;
import com.highlight.entity.PanelShot;

import java.util.List;

/**
 * Structured output of the script call: the empty location and the panels in reading order.
 */
public record ComicScript(
		@JsonPropertyDescription("The scene's location with no people in it, at most 60 words of English: "
								 + "architecture, furniture, objects, light for the time of day, weather. No names")
		String backgroundDescription,
		@JsonPropertyDescription("Panels in reading order")
		List<Panel> panels) {

	public record Panel(
			PanelShot shot,
			PanelAspect aspect,
			@JsonPropertyDescription("Named cast members visible in the panel, at most 3; empty when none")
			List<Figure> characters,
			@JsonPropertyDescription("What the panel shows, in English: placement, action, camera angle, light. "
									 + "Visible characters only as [A], [B], [C] in the order of characters. No names, "
									 + "no dialog")
			String composition,
			@JsonPropertyDescription("Unnamed people in the panel, in English, e.g. 'two footmen by the door'; empty "
									 + "when none")
			String extras,
			@JsonPropertyDescription("Dialog lines shown in the panel, at most 2, in speaking order; empty when none")
			List<Line> dialog,
			@JsonPropertyDescription("One sentence of the scene text that the panel shows, copied character for "
									 + "character")
			String sourceQuote) {
	}

	public record Figure(
			@JsonPropertyDescription("The character's name as the cast gives it")
			String name,
			@JsonPropertyDescription("Pose, action, expression and gaze, in English, without names")
			String pose,
			@JsonPropertyDescription("Only for someone not in the cast or other characters: apparent age, build, "
									 + "hair and clothing in English, at most 30 words, the same in every panel; empty "
									 + "for known characters")
			String looks) {
	}

	public record Line(
			@JsonPropertyDescription("Name of the character who says the line, as the cast gives it")
			String speaker,
			@JsonPropertyDescription("The spoken words copied character for character from the scene text, in the "
									 + "book's language, without the narration around them")
			String quote) {
	}
}
