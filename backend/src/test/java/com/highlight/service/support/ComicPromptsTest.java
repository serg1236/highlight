package com.highlight.service.support;

import com.highlight.ai.PanelReviewInput.ChecklistItem;
import com.highlight.entity.CameraFacing;
import com.highlight.entity.PanelShot;
import com.highlight.entity.TimeOfDay;
import com.highlight.service.support.ComicPrompts.Figure;
import com.highlight.service.support.ComicPrompts.PanelInput;
import com.highlight.service.support.ComicPrompts.SceneLook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ComicPromptsTest {

	private static final String FULL_BLEED = "One full-bleed illustration: the artwork runs to all four edges of the "
											 + "image, with no border, margin, frame line or band.";

	private static final String NO_TEXT = "No text, letters, speech bubbles, captions, sound effects or signatures.";

	private static final String BACKGROUND_START = FULL_BLEED + "\nDraw the empty location of a comic scene: a "
												   + "background plate with no people, animals or figures in it, "
												   + "wide view at eye level. " + NO_TEXT;

	private static final String PANEL_START = FULL_BLEED + "\nDraw one frame of a comic scene, not a page or a strip. "
											  + NO_TEXT + "\n";

	@Test
	void background_emptyLocationWithTimeSettingLayoutAndStyle() {
		assertEquals(BACKGROUND_START
					 + "\n\nLocation: a ballroom with chandeliers\nAlso described as: crowded assembly rooms"
					 + "\nRoom layout: windows: left wall; stage: back wall. The view faces the back wall and shows "
					 + "as many of these as it can, each on its wall."
					 + "\nTime of day: evening\n\nSetting: Regency England\nArt style: inked\n" + FULL_BLEED,
				ComicPrompts.background("inked", "Regency England", "crowded assembly rooms", TimeOfDay.EVENING,
						"a ballroom with chandeliers", "windows: left wall; stage: back wall", CameraFacing.BACK));
	}

	@Test
	void background_unknownTimeNoSettingNoLayout_leavesThemOutAndNamesTheSide() {
		assertEquals(BACKGROUND_START + "\n\nLocation: a lane\nThe view faces the front wall.\n\nArt style: inked\n"
					 + FULL_BLEED,
				ComicPrompts.background("inked", null, " ", TimeOfDay.UNKNOWN, "a lane", " ", CameraFacing.FRONT));
	}

	@Test
	void turnedBackground_drawsOtherSideOfPrimaryPlate() {
		assertEquals(BACKGROUND_START
					 + "\n\nImage 1 shows this location, empty, facing its back wall. Draw the same room with the "
					 + "camera turned to face its front wall: keep the architecture, materials, furniture style, light "
					 + "and colour palette of image 1, but show the front wall, which image 1 does not show. Do not "
					 + "copy the view of image 1."
					 + "\n\nLocation: a bedroom\nAlso described as: the attic"
					 + "\nRoom layout: bed: back wall; door: front wall. The view faces the front wall and shows as "
					 + "many of these as it can, each on its wall."
					 + "\nTime of day: night\n\nSetting: Victorian London\nArt style: inked\n" + FULL_BLEED,
				ComicPrompts.turnedBackground("inked", "Victorian London", "the attic", TimeOfDay.NIGHT, "a bedroom",
						"bed: back wall; door: front wall", CameraFacing.BACK, CameraFacing.FRONT));
	}

	@Test
	void panel_numbersReferencesAndReplacesLabels() {
		// given
		var input = new PanelInput(PanelShot.CLOSE_UP, "[A] turns away from [B]", " ", List.of(
				new Figure("A", "frowns at [B]", 3, false, "tall man in a dark coat", null),
				new Figure("B", "smiles", null, false, null, null)), 1, CameraFacing.BACK, 2, "window: left wall",
				CameraFacing.LEFT, "Regency England", "make it rain");

		// when
		var actual = ComicPrompts.panel("inked", input);

		// then
		assertEquals(PANEL_START
					 + "\nImage 1 shows the location of the scene, empty, facing its back wall: keep its architecture, "
					 + "furniture, light and colour palette."
					 + "\nImage 2 is an earlier panel of this scene seen from the same side: keep the same room, light "
					 + "and looks of the people."
					 + "\nRoom layout: window: left wall."
					 + "\nCamera faces: left wall. Keep every object where the room layout puts it; draw only what "
					 + "this view shows. Image 1 faces another side: take only the room's look from it, not its view."
					 + "\nImage 3 is the reference of person A: draw exactly this person, with the same face, hair, "
					 + "build and clothing, in the pose below, not the reference pose. Person A: tall man in a dark "
					 + "coat"
					 + "\nPerson B has no reference image."
					 + "\n\nShot: close-up: head and shoulders"
					 + "\nPanel: person A turns away from person B"
					 + "\nPoses:\n- Person A: frowns at person B\n- Person B: smiles"
					 + "\nNo other people."
					 + "\nChange requested: make it rain"
					 + "\n\nSetting: Regency England\nArt style: inked\n" + FULL_BLEED, actual);
	}

	@Test
	void panel_noBackgroundNoFiguresWithExtras() {
		// given
		var input = new PanelInput(PanelShot.ESTABLISHING, "a carriage arrives", "two footmen", List.of(), null, null,
				null, null, null, null, null);

		// when
		var actual = ComicPrompts.panel("inked", input);

		// then
		assertEquals(PANEL_START
					 + "\n\nShot: establishing shot: the whole location, figures small"
					 + "\nPanel: a carriage arrives"
					 + "\nOther people, drawn as anonymous extras: two footmen"
					 + "\n\nArt style: inked\n" + FULL_BLEED, actual);
	}

	@Test
	void panel_backgroundWithoutCamera_letsTheCameraTurn() {
		// given
		var input = new PanelInput(PanelShot.WIDE, "a ballroom", null, List.of(), 1, CameraFacing.BACK, null, " ",
				null, null, null);

		// when
		var actual = ComicPrompts.panel("inked", input);

		// then
		assertEquals(PANEL_START
					 + "\nImage 1 shows the location of the scene, empty, facing its back wall: keep its architecture, "
					 + "furniture, light and colour palette."
					 + "\nThe camera may come closer or turn, but every object stays where it is in the room."
					 + "\n\nShot: " + PanelShot.WIDE.description()
					 + "\nPanel: a ballroom"
					 + "\nNo other people."
					 + "\n\nArt style: inked\n" + FULL_BLEED, actual);
	}

	@ParameterizedTest
	@MethodSource("sceneFigures")
	void panel_sceneLooks_describeEachKindOfReference(Figure figure, String expectedLine) {
		// given
		var input = new PanelInput(PanelShot.MEDIUM, "[A] waits", null, List.of(figure), null, null, null, null, null,
				null, null);

		// when
		var actual = ComicPrompts.panel("inked", input);

		// then
		assertEquals(PANEL_START + "\n" + expectedLine
					 + "\n\nShot: " + PanelShot.MEDIUM.description()
					 + "\nPanel: person A waits\nPoses:\n- Person A: waits\nNo other people."
					 + "\n\nArt style: inked\n" + FULL_BLEED, actual);
	}

	static Stream<Arguments> sceneFigures() {
		var look = "Outfit: a white nightshirt. Carries: a candle.";
		var sceneLook = new SceneLook("a white nightshirt", null, "a candle");
		return Stream.of(
				Arguments.of(new Figure("A", "waits", 1, true, null, sceneLook),
						"Image 1 shows person A as they look in this scene: draw exactly this person, with the same "
						+ "face, hair, build, clothing and props, in the pose below, not the reference pose. "
						+ "Person A: " + look),
				Arguments.of(new Figure("A", "waits", 1, false, null, sceneLook),
						"Image 1 is the reference of person A: draw exactly this person, with the same face, hair and "
						+ "build, in the pose below, not the reference pose. In this scene person A looks like this "
						+ "instead of the reference's clothing: " + look),
				Arguments.of(new Figure("A", "waits", null, false, "male; grey hair", sceneLook),
						"Person A has no reference image. Person A: male; grey hair In this scene: " + look));
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', nullValues = "-", value = {
			"a nightshirt | a light from the head. | a candle | Outfit: a nightshirt. Features: a light from the head. "
			+ "Carries: a candle.",
			"a nightshirt | ' ' | - | Outfit: a nightshirt."
	})
	void sceneLookText_joinsNonBlankParts(String outfit, String features, String props, String expected) {
		assertEquals(expected, SceneLook.of(outfit, features, props).text());
	}

	@Test
	void sceneLookOf_everyPartBlank_returnsNull() {
		assertNull(SceneLook.of(null, "", " "));
	}

	@Test
	void costume_editsPortraitIntoSceneLook() {
		assertEquals("Edit this character reference image to show the same person as they look in one scene of the "
					 + "story. Keep the face, hair, body proportions and art style; change the clothing and add the "
					 + "features and props to match the description.\n\n" + ComicPrompts.LOOK_FRAMING
					 + "\n\nArt style: comic illustration\n\nIn this scene: Outfit: a nightshirt.",
				ComicPrompts.costume("comic page", "Outfit: a nightshirt."));
	}

	@Test
	void lookFromText_drawsNewReference() {
		assertEquals(ComicPrompts.LOOK_FRAMING + "\n\nArt style: inked\n\nCharacter: Features: a child.",
				ComicPrompts.lookFromText("inked", "Features: a child."));
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = {
			"Graphic novel comic page in a whimsical style | Graphic novel comic illustration in a whimsical style",
			"Manga strips with a clean page layout | Manga illustration with a clean composition",
			"GRAPHIC NOVEL PAGE, panel layouts | GRAPHIC NOVEL illustration, composition",
			"Watercolour storybook art | Watercolour storybook art"
	})
	void background_styleWithPageWords_drawsAnIllustration(String style, String expected) {
		assertEquals(BACKGROUND_START + "\n\nLocation: a lane\nThe view faces the back wall.\n\nArt style: "
					 + expected + "\n" + FULL_BLEED,
				ComicPrompts.background(style, null, null, TimeOfDay.UNKNOWN, "a lane", null, CameraFacing.BACK));
	}

	@Test
	void checklist_coversPeopleLooksActionRoomTextFrameAndAnatomy() {
		// given
		var input = new PanelInput(PanelShot.MEDIUM, "[A] hands [B] a candle", "a maid", List.of(
				new Figure("A", "smiles at [B]", 3, true, null, new SceneLook("a nightshirt", "a thin nose", "a candle")),
				new Figure("B", "reaches out", 4, false, null, new SceneLook(null, "bare feet", null)),
				new Figure("C", "watches", 5, false, "a tall man", null),
				new Figure("D", "sleeps", null, false, "an old woman", new SceneLook("a nightgown", null, null))), 1, CameraFacing.BACK, 2,
				"window: left wall", CameraFacing.LEFT, null, null);

		// when
		var actual = ComicPrompts.checklist(input);

		// then
		assertEquals(List.of(
				new ChecklistItem("people", "Exactly these people, each once: person A, person B, person C, person D; "
											+ "besides them only anonymous extras: a maid."),
				new ChecklistItem("person-A-face", "Person A is the person of image 4: the same face, apparent age, "
												   + "hair, facial hair and build."),
				new ChecklistItem("person-A-outfit", "Person A wears the clothing of image 4. Outfit: a nightshirt."),
				new ChecklistItem("person-A-details", "Person A has the features and props as image 4 shows them. "
													  + "Features: a thin nose. Carries: a candle."),
				new ChecklistItem("person-B-face", "Person B is the person of image 5: the same face, apparent age, "
												   + "hair, facial hair and build, except where the features in "
												   + "person-B-details say otherwise."),
				new ChecklistItem("person-B-details", "Person B. Features: bare feet."),
				new ChecklistItem("person-C-face", "Person C is the person of image 6: the same face, apparent age, "
												   + "hair, facial hair and build."),
				new ChecklistItem("person-C-outfit", "Person C wears the clothing of image 6."),
				new ChecklistItem("person-D-look", "Person D: an old woman"),
				new ChecklistItem("person-D-outfit", "Person D. Outfit: a nightgown."),
				new ChecklistItem("action", "The panel shows: person A hands person B a candle Person A: smiles at "
											+ "person B. Person B: reaches out. Person C: watches. Person D: sleeps."),
				new ChecklistItem("room", "The camera faces the left wall; every fixed object is where the room layout "
										  + "puts it: window: left wall."),
				new ChecklistItem("text", NO_TEXT),
				new ChecklistItem("frame", "No border, frame line, margin or plain band: the artwork reaches all four "
										   + "edges."),
				new ChecklistItem("anatomy", "No malformed faces, hands or bodies, and no person drawn twice.")),
				actual);
	}

	@ParameterizedTest
	@MethodSource("partialLooks")
	void checklist_partOfTheLookUnknown_checksOnlyWhatIsKnown(Figure figure, List<ChecklistItem> expected) {
		// given
		var input = new PanelInput(PanelShot.MEDIUM, "[A] waits", null, List.of(figure), null, null, null, null, null,
				null, null);

		// when
		var actual = ComicPrompts.checklist(input).stream().filter(item -> item.id().startsWith("person-")).toList();

		// then
		assertEquals(expected, actual);
	}

	static Stream<Arguments> partialLooks() {
		var face = new ChecklistItem("person-A-face", "Person A is the person of image 2: the same face, apparent age, "
													  + "hair, facial hair and build.");
		return Stream.of(
				Arguments.of(new Figure("A", "waits", null, false, " ", null), List.of()),
				Arguments.of(new Figure("A", "waits", null, false, null, new SceneLook(null, null, "a candle")),
						List.of(new ChecklistItem("person-A-details", "Person A. Carries: a candle."))),
				Arguments.of(new Figure("A", "waits", 1, true, null, null), List.of(face,
						new ChecklistItem("person-A-outfit", "Person A wears the clothing of image 2."))),
				Arguments.of(new Figure("A", "waits", 1, true, null, new SceneLook(" ", "a scar", null)), List.of(face,
						new ChecklistItem("person-A-outfit", "Person A wears the clothing of image 2."),
						new ChecklistItem("person-A-details", "Person A has the features and props as image 2 shows "
															  + "them. Features: a scar."))),
				Arguments.of(new Figure("A", "waits", 1, false, null, new SceneLook("a coat", null, null)),
						List.of(face, new ChecklistItem("person-A-outfit", "Person A. Outfit: a coat."))));
	}

	@Test
	void checklist_emptyLocationWithoutCamera_checksPeopleAndRoomByBackground() {
		// given
		var input = new PanelInput(PanelShot.WIDE, "an empty hall", null, List.of(), 1, CameraFacing.BACK, null, null,
				null, null, null);

		// when
		var actual = ComicPrompts.checklist(input);

		// then
		assertEquals(List.of(new ChecklistItem("people", "No people at all."),
				new ChecklistItem("action", "The panel shows: an empty hall"),
				new ChecklistItem("room", "The same room as image 2.")), actual.subList(0, 3));
	}

	@Test
	void referenceCaptions_numberReferencesAfterThePanel() {
		// given
		var input = new PanelInput(PanelShot.MEDIUM, "[A] and [B] talk", null, List.of(
				new Figure("A", "talks", 3, true, null, null),
				new Figure("B", "listens", 4, false, null, null),
				new Figure("C", "waits", null, false, "a boy", null)), 1, CameraFacing.FRONT, 2, null, null, null, null);

		// when
		var actual = ComicPrompts.referenceCaptions(input);

		// then
		assertEquals(List.of("Image 2: the empty location of the scene, facing its front wall.",
				"Image 3: an earlier panel of this scene, seen from the same side.", "Image 4: person A as they look in this scene.",
				"Image 5: the reference portrait of person B."), actual);
	}

	@Test
	void repair_editsPanelKeepingEverythingElse() {
		assertEquals(FULL_BLEED + "\nEdit image 1, a comic panel. Change only this: Replace the coat with a "
					 + "nightshirt\nKeep everything else as it is: the people, their poses, the room, the framing, the "
					 + "light and the art style. The other images are the references the panel was drawn from: the "
					 + "empty location and the people's looks. " + NO_TEXT + "\n\nArt style: comic illustration\n"
					 + FULL_BLEED,
				ComicPrompts.repair("comic page", " Replace the coat with a nightshirt "));
	}

	@Test
	void withFixes_appendsFaults() {
		assertEquals("draw it\nAn earlier drawing of this panel had these faults; avoid them: people: two men; "
					 + "frame: a border.", ComicPrompts.withFixes("draw it", List.of("people: two men",
				"frame: a border")));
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
