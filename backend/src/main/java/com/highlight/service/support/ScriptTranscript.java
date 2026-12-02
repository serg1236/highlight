package com.highlight.service.support;

import com.highlight.ai.ComicScript;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * Renders a comic script the way its reader meets it, for the script review: what each panel's picture shows and the
 * dialog lines in order. A note in parentheses follows a line that is not found in the scene, comes earlier in the
 * scene than the line before it, or is more than {@value #MIN_GAP} characters away from it. Narration is left out: it
 * is only read aloud, so the page must make sense without it.
 */
@Component
@RequiredArgsConstructor
public class ScriptTranscript {

	private static final int MIN_GAP = 500;

	private static final char FIRST_LABEL = 'A';

	private final QuoteLocator quoteLocator;

	public String render(ComicScript script, String scene) {
		var transcript = new StringBuilder();
		Integer previousEnd = null;
		for (var i = 0; i < script.panels().size(); i++) {
			var panel = script.panels().get(i);
			transcript.append(i == 0 ? "" : "\n\n").append("Panel ").append(i + 1).append("\nPicture: ")
					.append(picture(panel));
			for (var line : orEmpty(panel.dialog())) {
				if (isBlank(line.quote())) {
					continue;
				}
				transcript.append("\n").append(isBlank(line.speaker()) ? "Unknown" : line.speaker().strip())
						.append(": ").append(line.quote().strip());
				var found = locate(scene, previousEnd == null ? 0 : previousEnd, line.quote());
				transcript.append(note(found, previousEnd));
				if (found.isPresent()) {
					previousEnd = found.get().end();
				}
			}
		}
		return transcript.toString();
	}

	/**
	 * Looks after the previous line first, so a repeated phrase is not taken for its earlier occurrence.
	 */
	private Optional<TextSpan> locate(String scene, int from, String quote) {
		return quoteLocator.locate(scene, from, scene.length(), quote)
				.or(() -> quoteLocator.locate(scene, 0, scene.length(), quote))
				.or(() -> quoteLocator.locateApproximately(scene, from, scene.length(), quote))
				.or(() -> quoteLocator.locateApproximately(scene, 0, scene.length(), quote));
	}

	private static String note(Optional<TextSpan> found, Integer previousEnd) {
		if (found.isEmpty()) {
			return "\n(not found in the scene)";
		}
		if (previousEnd == null) {
			return "";
		}
		var gap = found.get().start() - previousEnd;
		if (gap < 0) {
			return "\n(comes earlier in the scene than the line before it)";
		}
		return gap > MIN_GAP
				? String.format(Locale.ROOT, "\n(%,d characters of the scene lie between this line and the one before it)", gap)
				: "";
	}

	/**
	 * The composition with names instead of labels, the visible characters with their poses, and the extras.
	 */
	private static String picture(ComicScript.Panel panel) {
		var figures = orEmpty(panel.characters());
		var composition = panel.composition() == null ? "" : panel.composition().strip();
		for (var i = 0; i < figures.size(); i++) {
			composition = composition.replace("[" + (char) (FIRST_LABEL + i) + "]",
					Objects.requireNonNullElse(figures.get(i).name(), "someone"));
		}
		var picture = new StringBuilder(composition);
		for (var figure : figures) {
			if (!isBlank(figure.pose())) {
				picture.append(" ").append(figure.name()).append(": ").append(figure.pose().strip()).append(".");
			}
		}
		if (!isBlank(panel.extras())) {
			picture.append(" Also: ").append(panel.extras().strip());
		}
		return picture.toString();
	}

	private static <T> List<T> orEmpty(List<T> list) {
		return list == null ? List.of() : list;
	}

	private static boolean isBlank(String value) {
		return value == null || value.isBlank();
	}
}
