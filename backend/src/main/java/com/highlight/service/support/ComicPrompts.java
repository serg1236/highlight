package com.highlight.service.support;

import com.highlight.entity.CameraFacing;
import com.highlight.entity.PanelShot;
import com.highlight.entity.TimeOfDay;

import com.highlight.ai.PanelReviewInput.ChecklistItem;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * Image prompts for comics. Both ask for one full-bleed illustration, at the start and again at the end, and strip
 * page layout words from the style text (such as "comic page"), because image models draw borders and margins for
 * them; both forbid any text, because speech bubbles are drawn later in code. Prompts never contain names or book
 * text: characters are "person A", "person B" and so on, tied to their reference images by number.
 */
public final class ComicPrompts {

	static final String FULL_BLEED = "One full-bleed illustration: the artwork runs to all four edges of the image, "
									 + "with no border, margin, frame line or band.";

	static final String NO_TEXT = "No text, letters, speech bubbles, captions, sound effects or signatures.";

	static final String SOMEONE = "someone";

	/**
	 * Framing of a scene look: a character reference that may hold props, unlike a portrait.
	 */
	static final String LOOK_FRAMING = "A single character reference image, not a comic page: exactly one person, "
									   + "full body from head to feet, front three-quarter view, neutral standing pose, "
									   + "holding the props named below, plain off-white background. No scenery, no other "
									   + "people, no text.";

	private static final Pattern LABEL = Pattern.compile("\\[([A-Z])]");

	/**
	 * Page formats in a style text, such as "comic page" or "manga strip"; they become "comic illustration".
	 */
	private static final Pattern PAGE_WORDS = Pattern.compile(
			"\\b(comic|graphic novel|manga|webtoon)\\s+(?:page|strip|spread)s?\\b", Pattern.CASE_INSENSITIVE);

	private static final Pattern LAYOUT_WORDS = Pattern.compile("\\b(?:page|panel)\\s+layouts?\\b",
			Pattern.CASE_INSENSITIVE);

	private ComicPrompts() {
	}

	/**
	 * A visible character of a panel.
	 *
	 * @param referenceImage number of the character's reference image (1-based); null when it has none
	 * @param sceneReference whether the reference image already shows the character's look in this scene, rather
	 *                       than their portrait
	 * @param description    English looks of the character; null when unknown. Left out when a scene look replaces
	 *                       the reference's clothing, because it describes that clothing
	 * @param sceneLook      outfit, features and props in this scene; null when the reference
	 *                       already matches the scene
	 */
	public record Figure(String label, String pose, Integer referenceImage, boolean sceneReference,
						 String description, SceneLook sceneLook) {
	}

	/**
	 * A character's look in one scene; {@link #of} gives null instead of one with every part blank.
	 */
	public record SceneLook(String outfit, String features, String props) {

		public static SceneLook of(String outfit, String features, String props) {
			return isBlank(outfit) && isBlank(features) && isBlank(props) ? null
					: new SceneLook(outfit, features, props);
		}

		/**
		 * The look as prompt text, e.g. "Outfit: a white nightgown. Features: bare feet. Carries: a candle."
		 */
		public String text() {
			return joinParts(outfit, features, props);
		}

		String outfitText() {
			return joinParts(outfit, null, null);
		}

		String detailsText() {
			return joinParts(null, features, props);
		}

		boolean hasDetails() {
			return hasFeatures() || !isBlank(props);
		}

		boolean hasFeatures() {
			return !isBlank(features);
		}

		private static String joinParts(String outfit, String features, String props) {
			var parts = new ArrayList<String>();
			addPart(parts, "Outfit", outfit);
			addPart(parts, "Features", features);
			addPart(parts, "Carries", props);
			return String.join(" ", parts);
		}
	}

	/**
	 * @param backgroundImage  number of the background reference image; null when there is none
	 * @param backgroundFacing the side the background image faces; null when there is none
	 * @param anchorImage      number of an earlier panel of the same view used as a reference; null when there is none
	 * @param roomLayout       where the fixed objects of the panel's location are; null when unknown
	 * @param cameraFacing     which side of the location the camera looks at; null when unknown
	 * @param userChange       extra instruction from a regeneration request; null when none
	 */
	public record PanelInput(PanelShot shot, String composition, String extras, List<Figure> figures,
							 Integer backgroundImage, CameraFacing backgroundFacing, Integer anchorImage,
							 String roomLayout, CameraFacing cameraFacing, String setting, String userChange) {
	}

	/**
	 * Edits a portrait into the character's look in one scene: same person, other clothes, features and props.
	 */
	public static String costume(String style, String sceneLook) {
		return "Edit this character reference image to show the same person as they look in one scene of the story. "
			   + "Keep the face, hair, body proportions and art style; change the clothing and add the features and "
			   + "props to match the description.\n\n" + LOOK_FRAMING + "\n\nArt style: " + cleanStyle(style)
			   + "\n\nIn this scene: " + sceneLook;
	}

	/**
	 * Draws the character's look in one scene from text, when the scene changes their body and an edit of the
	 * portrait would keep the wrong one.
	 */
	public static String lookFromText(String style, String sceneLook) {
		return LOOK_FRAMING + "\n\nArt style: " + cleanStyle(style) + "\n\nCharacter: " + sceneLook;
	}

	/**
	 * The primary plate of a location: the empty place seen facing one side, drawn from text.
	 */
	public static String background(String style, String setting, String location, TimeOfDay timeOfDay,
									String description, String roomLayout, CameraFacing facing) {
		var prompt = backgroundStart();
		appendLocation(prompt, setting, location, timeOfDay, description, roomLayout, facing);
		return appendStyle(prompt, style);
	}

	/**
	 * A plate of a location's secondary side, drawn from its primary plate (image 1) so both show one room.
	 */
	public static String turnedBackground(String style, String setting, String location, TimeOfDay timeOfDay,
										  String description, String roomLayout, CameraFacing primaryFacing,
										  CameraFacing facing) {
		var prompt = backgroundStart();
		prompt.append("\n\nImage 1 shows this location, empty, facing its ").append(primaryFacing.label())
				.append(". Draw the same room with the camera turned to face its ").append(facing.label())
				.append(": keep the architecture, materials, furniture style, light and colour palette of image 1, "
						+ "but show the ").append(facing.label()).append(", which image 1 does not show. Do not "
																	   + "copy the view of image 1.");
		appendLocation(prompt, setting, location, timeOfDay, description, roomLayout, facing);
		return appendStyle(prompt, style);
	}

	private static StringBuilder backgroundStart() {
		return new StringBuilder(FULL_BLEED).append("\nDraw the empty location of a comic scene: a background plate "
													+ "with no people, animals or figures in it, wide view at eye "
													+ "level. ").append(NO_TEXT);
	}

	private static void appendLocation(StringBuilder prompt, String setting, String location, TimeOfDay timeOfDay,
									   String description, String roomLayout, CameraFacing facing) {
		prompt.append("\n\nLocation: ").append(description);
		if (location != null && !location.isBlank()) {
			prompt.append("\nAlso described as: ").append(location);
		}
		if (roomLayout != null && !roomLayout.isBlank()) {
			prompt.append("\nRoom layout: ").append(roomLayout).append(". The view faces the ").append(facing.label())
					.append(" and shows as many of these as it can, each on its wall.");
		} else {
			prompt.append("\nThe view faces the ").append(facing.label()).append(".");
		}
		if (timeOfDay != null && timeOfDay != TimeOfDay.UNKNOWN) {
			prompt.append("\nTime of day: ").append(timeOfDay.name().toLowerCase(Locale.ROOT));
		}
		appendSetting(prompt, setting);
	}

	public static String panel(String style, PanelInput input) {
		var prompt = new StringBuilder(FULL_BLEED).append("\nDraw one frame of a comic scene, not a page or a strip. ")
				.append(NO_TEXT).append("\n");
		var backgroundFacing = backgroundFacing(input);
		if (input.backgroundImage() != null) {
			prompt.append("\nImage ").append(input.backgroundImage())
					.append(" shows the location of the scene, empty, facing its ").append(backgroundFacing.label())
					.append(": keep its architecture, furniture, light and colour palette.");
		}
		if (input.anchorImage() != null) {
			prompt.append("\nImage ").append(input.anchorImage()).append(" is an earlier panel of this scene seen from "
																		+ "the same side: keep the same room, light and "
																		+ "looks of the people.");
		}
		if (!isBlank(input.roomLayout())) {
			prompt.append("\nRoom layout: ").append(input.roomLayout()).append(".");
		}
		if (input.cameraFacing() != null) {
			prompt.append("\nCamera faces: ").append(input.cameraFacing().label()).append(". Keep every object where "
																				  + "the room layout puts it; draw only "
																				  + "what this view shows.");
			if (input.backgroundImage() != null && backgroundFacing != input.cameraFacing()) {
				prompt.append(" Image ").append(input.backgroundImage()).append(" faces another side: take only the "
																			   + "room's look from it, not its view.");
			}
		} else if (input.backgroundImage() != null) {
			prompt.append("\nThe camera may come closer or turn, but every object stays where it is in the room.");
		}
		for (var figure : input.figures()) {
			prompt.append("\n").append(figureLine(figure));
		}
		prompt.append("\n\nShot: ").append(input.shot().description());
		prompt.append("\nPanel: ").append(withLabels(input.composition()));
		if (!input.figures().isEmpty()) {
			prompt.append("\nPoses:");
			input.figures().forEach(figure -> prompt.append("\n- Person ").append(figure.label()).append(": ")
					.append(withLabels(figure.pose())));
		}
		if (input.extras() != null && !input.extras().isBlank()) {
			prompt.append("\nOther people, drawn as anonymous extras: ").append(input.extras());
		} else {
			prompt.append("\nNo other people.");
		}
		if (input.userChange() != null && !input.userChange().isBlank()) {
			prompt.append("\nChange requested: ").append(input.userChange());
		}
		appendSetting(prompt, input.setting());
		return appendStyle(prompt, style);
	}

	/**
	 * Edits a drawn panel to fix one fault found by its review. The panel is image 1; the references it was drawn
	 * from follow it.
	 */
	public static String repair(String style, String fix) {
		var prompt = new StringBuilder(FULL_BLEED).append("\nEdit image 1, a comic panel. Change only this: ")
				.append(fix.strip()).append("\nKeep everything else as it is: the people, their poses, the room, the "
											+ "framing, the light and the art style. The other images are the "
											+ "references the panel was drawn from: the empty location and the "
											+ "people's looks. ").append(NO_TEXT).append("\n");
		return appendStyle(prompt, style);
	}

	/**
	 * The panel prompt with the faults of an earlier drawing, to draw the panel again.
	 */
	public static String withFixes(String panelPrompt, List<String> faults) {
		return panelPrompt + "\nAn earlier drawing of this panel had these faults; avoid them: "
			   + String.join("; ", faults) + ".";
	}

	/**
	 * What a review checks in a panel drawn from {@code input}: the people in it and how each looks, the action, the
	 * room, and no text, frame or malformed bodies. Image numbers are those of the review, where the panel is image 1
	 * and the references follow it.
	 */
	public static List<ChecklistItem> checklist(PanelInput input) {
		var items = new ArrayList<ChecklistItem>();
		var people = input.figures().stream().map(figure -> "person " + figure.label()).toList();
		var extras = isBlank(input.extras()) ? "" : "; besides them only anonymous extras: " + input.extras();
		items.add(new ChecklistItem("people", people.isEmpty()
				? (extras.isEmpty() ? "No people at all." : "Only anonymous extras: " + input.extras() + ".")
				: "Exactly these people, each once: " + String.join(", ", people) + extras + "."));
		for (var figure : input.figures()) {
			items.addAll(lookItems(figure));
		}
		var action = new StringBuilder("The panel shows: ").append(withLabels(input.composition()));
		input.figures().forEach(figure -> action.append(" Person ").append(figure.label()).append(": ")
				.append(withLabels(figure.pose())).append("."));
		items.add(new ChecklistItem("action", action.toString()));
		if (input.cameraFacing() != null) {
			items.add(new ChecklistItem("room", "The camera faces the " + input.cameraFacing().label() + "; every "
												+ "fixed object is where the room layout puts it"
												+ (isBlank(input.roomLayout()) ? "." : ": " + input.roomLayout() + ".")));
		} else if (input.backgroundImage() != null) {
			items.add(new ChecklistItem("room", "The same room as image " + (input.backgroundImage() + 1) + "."));
		}
		items.add(new ChecklistItem("text", NO_TEXT));
		items.add(new ChecklistItem("frame", "No border, frame line, margin or plain band: the artwork reaches all "
											 + "four edges."));
		items.add(new ChecklistItem("anatomy", "No malformed faces, hands or bodies, and no person drawn twice."));
		return items;
	}

	/**
	 * Captions of the review's reference images, in the order of the drawing's references (the drawing's image n is
	 * the review's image n + 1, after the panel).
	 */
	public static List<String> referenceCaptions(PanelInput input) {
		var captions = new TreeMap<Integer, String>();
		if (input.backgroundImage() != null) {
			captions.put(input.backgroundImage(), "the empty location of the scene, facing its "
												  + backgroundFacing(input).label());
		}
		if (input.anchorImage() != null) {
			captions.put(input.anchorImage(), "an earlier panel of this scene, seen from the same side");
		}
		for (var figure : input.figures()) {
			if (figure.referenceImage() != null) {
				captions.put(figure.referenceImage(), figure.sceneReference()
						? "person " + figure.label() + " as they look in this scene"
						: "the reference portrait of person " + figure.label());
			}
		}
		return captions.entrySet().stream()
				.map(entry -> "Image " + (entry.getKey() + 1) + ": " + entry.getValue() + ".")
				.toList();
	}

	/**
	 * What a review checks in one person's appearance, split so that right clothes cannot make up for a wrong face.
	 * With a reference image the face item names only the image: a text such as "a thin nose" also fits other people.
	 */
	private static List<ChecklistItem> lookItems(Figure figure) {
		var items = new ArrayList<ChecklistItem>();
		var person = "Person " + figure.label();
		var id = "person-" + figure.label();
		var look = figure.sceneLook();
		if (figure.referenceImage() == null) {
			if (!isBlank(figure.description())) {
				items.add(new ChecklistItem(id + "-look", person + ": " + figure.description().strip()));
			}
			if (look != null) {
				addLookItems(items, id, person, look);
			}
			return items;
		}
		var image = "image " + (figure.referenceImage() + 1);
		var face = person + " is the person of " + image + ": the same face, apparent age, hair, facial hair and build";
		if (figure.sceneReference()) {
			items.add(new ChecklistItem(faceItemId(figure), face + "."));
			items.add(new ChecklistItem(id + "-outfit", person + " wears the clothing of " + image + "."
														+ (look == null || isBlank(look.outfit()) ? ""
					: " " + look.outfitText())));
			if (look != null && look.hasDetails()) {
				items.add(new ChecklistItem(id + "-details", person + " has the features and props as " + image
															 + " shows them. " + look.detailsText()));
			}
		} else if (look == null) {
			items.add(new ChecklistItem(faceItemId(figure), face + "."));
			items.add(new ChecklistItem(id + "-outfit", person + " wears the clothing of " + image + "."));
		} else {
			items.add(new ChecklistItem(faceItemId(figure), face + (!look.hasFeatures() ? "."
					: ", except where the features in " + id + "-details say otherwise.")));
			addLookItems(items, id, person, look);
		}
		return items;
	}

	/**
	 * Id of the checklist item on a person's face.
	 */
	static String faceItemId(Figure figure) {
		return "person-" + figure.label() + "-face";
	}

	private static void addLookItems(List<ChecklistItem> items, String id, String person, SceneLook look) {
		if (!isBlank(look.outfit())) {
			items.add(new ChecklistItem(id + "-outfit", person + ". " + look.outfitText()));
		}
		if (look.hasDetails()) {
			items.add(new ChecklistItem(id + "-details", person + ". " + look.detailsText()));
		}
	}

	/**
	 * Replaces every whole-word occurrence of the names, longest first and ignoring case, with "someone", so a name
	 * the model wrote despite the instructions never reaches the image model.
	 */
	public static String withoutNames(String text, Collection<String> names) {
		if (text == null) {
			return null;
		}
		var sorted = new ArrayList<>(names.stream().filter(name -> name != null && name.strip().length() > 1)
				.map(String::strip).distinct().toList());
		sorted.sort(Comparator.comparingInt(String::length).reversed());
		var result = text;
		for (var name : sorted) {
			result = Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(name) + "(?![\\p{L}\\p{N}])",
					Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(result).replaceAll(SOMEONE);
		}
		return result;
	}

	private static String figureLine(Figure figure) {
		var label = figure.label();
		var line = new StringBuilder();
		var sceneLook = figure.sceneLook() == null ? null : figure.sceneLook().text();
		if (figure.referenceImage() != null && figure.sceneReference()) {
			line.append("Image ").append(figure.referenceImage()).append(" shows person ").append(label)
					.append(" as they look in this scene: draw exactly this person, with the same face, hair, build, "
							+ "clothing and props, in the pose below, not the reference pose.");
			appendLooks(line, label, sceneLook);
		} else if (figure.referenceImage() != null && sceneLook != null) {
			line.append("Image ").append(figure.referenceImage()).append(" is the reference of person ").append(label)
					.append(": draw exactly this person, with the same face, hair and build, in the pose below, not "
							+ "the reference pose. In this scene person ").append(label)
					.append(" looks like this instead of the reference's clothing: ").append(sceneLook);
		} else if (figure.referenceImage() != null) {
			line.append("Image ").append(figure.referenceImage()).append(" is the reference of person ").append(label)
					.append(": draw exactly this person, with the same face, hair, build and clothing, in the pose "
							+ "below, not the reference pose.");
			appendLooks(line, label, figure.description());
		} else {
			line.append("Person ").append(label).append(" has no reference image.");
			appendLooks(line, label, figure.description());
			if (sceneLook != null) {
				line.append(" In this scene: ").append(sceneLook);
			}
		}
		return line.toString();
	}

	private static void appendLooks(StringBuilder line, String label, String looks) {
		if (!isBlank(looks)) {
			line.append(" Person ").append(label).append(": ").append(looks);
		}
	}

	private static void addPart(List<String> parts, String name, String value) {
		if (!isBlank(value)) {
			var text = value.strip();
			parts.add(name + ": " + text + (text.endsWith(".") ? "" : "."));
		}
	}

	private static CameraFacing backgroundFacing(PanelInput input) {
		return input.backgroundFacing() == null ? CameraFacing.BACK : input.backgroundFacing();
	}

	private static boolean isBlank(String value) {
		return value == null || value.isBlank();
	}

	private static String withLabels(String text) {
		return text == null ? "" : LABEL.matcher(text).replaceAll("person $1");
	}

	/**
	 * The art style without page layout words, then the full-bleed rule again, so it is the last thing the model reads.
	 */
	private static String appendStyle(StringBuilder prompt, String style) {
		return prompt.append("\nArt style: ").append(cleanStyle(style)).append("\n").append(FULL_BLEED).toString();
	}

	private static String cleanStyle(String style) {
		var cleaned = PAGE_WORDS.matcher(style).replaceAll("$1 illustration");
		return LAYOUT_WORDS.matcher(cleaned).replaceAll("composition");
	}

	private static void appendSetting(StringBuilder prompt, String setting) {
		if (setting != null && !setting.isBlank()) {
			prompt.append("\n\nSetting: ").append(setting);
		} else {
			prompt.append("\n");
		}
	}
}
