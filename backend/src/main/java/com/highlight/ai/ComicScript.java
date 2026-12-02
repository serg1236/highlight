package com.highlight.ai;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.highlight.entity.CameraFacing;
import com.highlight.entity.PanelAspect;
import com.highlight.entity.PanelShot;

import java.util.List;

/**
 * Structured output of the script call: the empty locations the panels play in, the panels in reading order, and how
 * each visible cast member looks in this scene. Each panel names its location and the side its camera faces, so it is
 * drawn over the background plate of that view.
 */
public record ComicScript(
		@JsonPropertyDescription("The places the panels play in, at most 3, in order of first appearance; the "
								 + "scene's location first")
		List<Location> locations,
		@JsonPropertyDescription("Panels in reading order")
		List<Panel> panels,
		@JsonPropertyDescription("How each named cast member who is visible in any panel looks in this scene, one "
								 + "entry per cast member")
		List<CastLook> cast) {

	public record Location(
			@JsonPropertyDescription("Short English name of the place, e.g. 'bedroom', 'corridor'. No names of "
									 + "people")
			String name,
			@JsonPropertyDescription("The place with no people in it, at most 60 words of English: architecture, "
									 + "furniture, objects, light for the time of day, weather. No names")
			String description,
			@JsonPropertyDescription("Up to 8 fixed objects of the place with the side they are on, seen from its "
									 + "establishing view, in English, e.g. 'window: left wall', 'door: front wall'. "
									 + "No names")
			List<String> roomLayout) {
	}

	public record Panel(
			PanelShot shot,
			PanelAspect aspect,
			@JsonPropertyDescription("Index of the panel's place in locations, from 0")
			Integer location,
			@JsonPropertyDescription("Named cast members visible in the panel, at most 3; empty when none")
			List<Figure> characters,
			@JsonPropertyDescription("What the panel shows, in English: placement, action, camera angle, light. "
									 + "Visible characters only as [A], [B], [C] in the order of characters. No names, "
									 + "no dialog, no looks or clothing of [A], [B] or [C]")
			String composition,
			@JsonPropertyDescription("Unnamed people in the panel, in English, e.g. 'two footmen by the door'; empty "
									 + "when none")
			String extras,
			@JsonPropertyDescription("Dialog lines shown in the panel, at most 2, in speaking order; empty when none")
			List<Line> dialog,
			@JsonPropertyDescription("One sentence of the scene text that the panel shows, copied character for "
									 + "character")
			String sourceQuote,
			@JsonPropertyDescription("Which side of the place the camera looks at: BACK is what the establishing view "
									 + "faces, FRONT the side behind it (a reverse shot), LEFT and RIGHT the sides")
			CameraFacing cameraFacing,
			@JsonPropertyDescription("Narrator's words that lead into the panel: a short passage of the scene's "
									 + "narration, never dialog, copied from the scene text in the book's language, at "
									 + "most 30 words; empty when the dialog carries the panel")
			String narration) {
	}

	public record Figure(
			@JsonPropertyDescription("The character's name as the cast gives it")
			String name,
			@JsonPropertyDescription("Pose, action, expression and gaze, in English, without names or clothing")
			String pose,
			@JsonPropertyDescription("Only for someone not in the cast or other characters: apparent age, build, "
									 + "hair and clothing in English, at most 30 words, the same in every panel; empty "
									 + "for known characters")
			String looks) {
	}

	public record CastLook(
			@JsonPropertyDescription("The character's name as the cast gives it")
			String name,
			@JsonPropertyDescription("What they wear in this scene from head to feet, with colours, in English, at most "
									 + "40 words. No names")
			String outfit,
			@JsonPropertyDescription("Distinctive visible features the scene states, in English; empty when none. No "
									 + "names")
			String features,
			@JsonPropertyDescription("What they carry, by shape, size and material, in English; empty when nothing")
			String props,
			@JsonPropertyDescription("Whether outfit, features or props differ from the reference looks in the cast")
			boolean differsFromReference,
			@JsonPropertyDescription("Whether the scene gives them another body, age or proportions than the "
									 + "reference looks")
			boolean bodyDiffers) {
	}

	public record Line(
			@JsonPropertyDescription("Name of the character who says the line, as the cast gives it")
			String speaker,
			@JsonPropertyDescription("Only the words the character says, from the scene text in the book's language: "
									 + "narration such as 'he said' removed, and the parts of one interrupted speech "
									 + "joined")
			String quote,
			@JsonPropertyDescription("How the line is said, as 1-2 short English audio directions separated by commas, "
									 + "e.g. 'whispers', 'angrily', 'laughs', 'frightened'; empty when neutral")
			String delivery) {
	}
}
