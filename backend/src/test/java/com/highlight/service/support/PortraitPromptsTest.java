package com.highlight.service.support;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PortraitPromptsTest {

	private static final String FRAMING = "A single character reference image, not a comic page: exactly one person, "
										  + "full body from head to feet, front three-quarter view, neutral standing "
										  + "pose, plain off-white background. No scenery, no props, no panels, no "
										  + "borders, no speech bubbles, no text.";

	private static final String COLOURS = "Colours named in the character description take priority over the "
										  + "style's palette.";

	@Test
	void base_framingThenStyleThenDescription() {
		assertEquals(FRAMING + "\n\nArt style: inked\n" + COLOURS + "\n\nCharacter: young woman",
				PortraitPrompts.base("inked", "young woman"));
	}

	@Test
	void look_keepsPersonAndChangesOutfit() {
		assertEquals("Edit this character reference image to show the same person later in the story. Keep the "
					 + "face, hair, body proportions and art style unless the description changes them; change the "
					 + "clothing and appearance to match the description.\n\n" + FRAMING + "\n\nArt style: inked\n"
					 + COLOURS + "\n\nCharacter: woman in grey coat",
				PortraitPrompts.look("inked", "woman in grey coat"));
	}

	@Test
	void edit_changesOnlyTheUserChange() {
		assertEquals("Edit this character reference image. Keep the same person, pose, framing, background and art "
					 + "style; change only this: add a hat\n\nArt style: inked",
				PortraitPrompts.edit("inked", "add a hat"));
	}
}
