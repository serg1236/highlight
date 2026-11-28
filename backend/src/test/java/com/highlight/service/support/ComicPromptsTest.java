package com.highlight.service.support;

import com.highlight.entity.PanelShot;
import com.highlight.entity.TimeOfDay;
import com.highlight.service.support.ComicPrompts.Figure;
import com.highlight.service.support.ComicPrompts.PanelInput;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ComicPromptsTest {

	private static final String NO_TEXT = "No text, letters, speech bubbles, captions, sound effects, signatures, "
										  + "panel borders or frames.";

	private static final String HEADROOM = "Leave the top fifth of the image free of faces and important detail "
										   + "(plain wall, sky or shadow), so speech bubbles can be added later.";

	@Test
	void background_emptyLocationWithTimeSettingAndStyle() {
		assertEquals("Draw the empty location of a comic scene: a background plate with no people, animals or "
					 + "figures in it, wide view at eye level, filling the whole image. " + NO_TEXT
					 + "\n\nLocation: a ballroom with chandeliers\nAlso described as: crowded assembly rooms"
					 + "\nTime of day: evening\n\nSetting: Regency England\nArt style: inked",
				ComicPrompts.background("inked", "Regency England", "crowded assembly rooms", TimeOfDay.EVENING,
						"a ballroom with chandeliers"));
	}

	@Test
	void background_unknownTimeAndNoSetting_leavesThemOut() {
		assertEquals("Draw the empty location of a comic scene: a background plate with no people, animals or "
					 + "figures in it, wide view at eye level, filling the whole image. " + NO_TEXT
					 + "\n\nLocation: a lane\n\nArt style: inked",
				ComicPrompts.background("inked", null, " ", TimeOfDay.UNKNOWN, "a lane"));
	}

	@Test
	void panel_numbersReferencesAndReplacesLabels() {
		// given
		var input = new PanelInput(PanelShot.CLOSE_UP, "[A] turns away from [B]", " ", List.of(
				new Figure("A", "frowns at [B]", 2, "tall man in a dark coat"),
				new Figure("B", "smiles", null, null)), 1, "Regency England", "make it rain");

		// when
		var actual = ComicPrompts.panel("inked", input);

		// then
		assertEquals("Draw a single comic panel, not a page: one frame of a scene, filling the whole image. " + NO_TEXT
					 + "\n" + HEADROOM + "\n"
					 + "\nImage 1 shows the location of the scene, empty: keep its architecture, furniture, light and "
					 + "colour palette. The camera may look from another angle or come closer."
					 + "\nImage 2 is the reference of person A: draw exactly this person, with the same face, hair, "
					 + "build and clothing, but in the pose below, not the reference pose. Person A: tall man in a "
					 + "dark coat"
					 + "\nPerson B has no reference image."
					 + "\n\nShot: close-up: head and shoulders"
					 + "\nPanel: person A turns away from person B"
					 + "\nPoses:\n- Person A: frowns at person B\n- Person B: smiles"
					 + "\nNo other people."
					 + "\nChange requested: make it rain"
					 + "\n\nSetting: Regency England\nArt style: inked", actual);
	}

	@Test
	void panel_noBackgroundNoFiguresWithExtras() {
		// given
		var input = new PanelInput(PanelShot.ESTABLISHING, "a carriage arrives", "two footmen", List.of(), null, null,
				null);

		// when
		var actual = ComicPrompts.panel("inked", input);

		// then
		assertEquals("Draw a single comic panel, not a page: one frame of a scene, filling the whole image. " + NO_TEXT
					 + "\n" + HEADROOM + "\n"
					 + "\n\nShot: establishing shot: the whole location, figures small"
					 + "\nPanel: a carriage arrives"
					 + "\nOther people, drawn as anonymous extras: two footmen"
					 + "\n\nArt style: inked", actual);
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = {
			"Mr. Darcy bows to Elizabeth | someone bows to someone",
			"Darcy's hat | someone's hat",
			"DARCY waits | someone waits",
			"Darcyville stays | Darcyville stays",
			"Олег стоїть | someone стоїть"
	})
	void withoutNames_replacesWholeNamesLongestFirst(String text, String expected) {
		assertEquals(expected, ComicPrompts.withoutNames(text,
				List.of("Darcy", "Mr. Darcy", "Elizabeth", "Олег", "A", " ")));
	}

	@Test
	void withoutNames_null_returnsNull() {
		assertNull(ComicPrompts.withoutNames(null, List.of("Darcy")));
	}
}
