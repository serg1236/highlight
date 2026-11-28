package com.highlight.service.support;

/**
 * Image prompts for portraits. The framing always overrides layout words in the style text (such as "comic
 * page"), because a reference image must show exactly one figure on a plain background.
 */
public final class PortraitPrompts {

	static final String FRAMING = """
			A single character reference image, not a comic page: exactly one person, full body from head to feet, \
			front three-quarter view, neutral standing pose, plain off-white background. No scenery, no props, no \
			panels, no borders, no speech bubbles, no text.""";

	static final String COLOURS = "Colours named in the character description take priority over the style's "
								  + "palette.";

	private PortraitPrompts() {
	}

	public static String base(String style, String description) {
		return FRAMING + "\n\nArt style: " + style + "\n" + COLOURS + "\n\nCharacter: " + description;
	}

	public static String look(String style, String description) {
		return "Edit this character reference image to show the same person later in the story. Keep the face, "
			   + "hair, body proportions and art style unless the description changes them; change the clothing "
			   + "and appearance to match the description.\n\n" + FRAMING + "\n\nArt style: " + style + "\n"
			   + COLOURS + "\n\nCharacter: " + description;
	}

	public static String edit(String style, String change) {
		return "Edit this character reference image. Keep the same person, pose, framing, background and art style; "
			   + "change only this: " + change + "\n\nArt style: " + style;
	}
}
