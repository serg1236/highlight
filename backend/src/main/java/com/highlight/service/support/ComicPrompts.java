package com.highlight.service.support;

import com.highlight.entity.PanelShot;
import com.highlight.entity.TimeOfDay;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Image prompts for comics. Both frame the image as one panel, overriding layout words in the style text (such as
 * "comic page"), and forbid any text, because speech bubbles are drawn later in code. Prompts never contain names
 * or book text: characters are "person A", "person B" and so on, tied to their reference images by number.
 */
public final class ComicPrompts {

	static final String NO_TEXT = "No text, letters, speech bubbles, captions, sound effects, signatures, panel "
								  + "borders or frames.";

	static final String HEADROOM = "Leave the top fifth of the image free of faces and important detail (plain wall, "
								   + "sky or shadow), so speech bubbles can be added later.";

	static final String SOMEONE = "someone";

	private static final Pattern LABEL = Pattern.compile("\\[([A-Z])]");

	private ComicPrompts() {
	}

	/**
	 * A visible character of a panel.
	 *
	 * @param referenceImage number of the character's reference image (1-based); null when it has none
	 * @param description    English looks of the character; null when unknown
	 */
	public record Figure(String label, String pose, Integer referenceImage, String description) {
	}

	/**
	 * @param backgroundImage number of the background reference image; null when there is none
	 * @param userChange      extra instruction from a regeneration request; null when none
	 */
	public record PanelInput(PanelShot shot, String composition, String extras, List<Figure> figures,
							 Integer backgroundImage, String setting, String userChange) {
	}

	public static String background(String style, String setting, String location, TimeOfDay timeOfDay,
									String description) {
		var prompt = new StringBuilder("Draw the empty location of a comic scene: a background plate with no "
									   + "people, animals or figures in it, wide view at eye level, filling the whole "
									   + "image. ").append(NO_TEXT);
		prompt.append("\n\nLocation: ").append(description);
		if (location != null && !location.isBlank()) {
			prompt.append("\nAlso described as: ").append(location);
		}
		if (timeOfDay != null && timeOfDay != TimeOfDay.UNKNOWN) {
			prompt.append("\nTime of day: ").append(timeOfDay.name().toLowerCase(Locale.ROOT));
		}
		appendSetting(prompt, setting);
		return prompt.append("\nArt style: ").append(style).toString();
	}

	public static String panel(String style, PanelInput input) {
		var prompt = new StringBuilder("Draw a single comic panel, not a page: one frame of a scene, filling the whole "
									   + "image. ").append(NO_TEXT).append("\n").append(HEADROOM).append("\n");
		if (input.backgroundImage() != null) {
			prompt.append("\nImage ").append(input.backgroundImage()).append(" shows the location of the scene, empty: "
																			+ "keep its architecture, furniture, light and colour palette. The camera may look "
																			+ "from another angle or come closer.");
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
		return prompt.append("\nArt style: ").append(style).toString();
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
		var line = new StringBuilder();
		if (figure.referenceImage() != null) {
			line.append("Image ").append(figure.referenceImage()).append(" is the reference of person ")
					.append(figure.label()).append(": draw exactly this person, with the same face, hair, build and "
														+ "clothing, but in the pose below, not the reference pose.");
		} else {
			line.append("Person ").append(figure.label()).append(" has no reference image.");
		}
		if (figure.description() != null && !figure.description().isBlank()) {
			line.append(" Person ").append(figure.label()).append(": ").append(figure.description());
		}
		return line.toString();
	}

	private static String withLabels(String text) {
		return text == null ? "" : LABEL.matcher(text).replaceAll("person $1");
	}

	private static void appendSetting(StringBuilder prompt, String setting) {
		if (setting != null && !setting.isBlank()) {
			prompt.append("\n\nSetting: ").append(setting);
		} else {
			prompt.append("\n");
		}
	}
}
