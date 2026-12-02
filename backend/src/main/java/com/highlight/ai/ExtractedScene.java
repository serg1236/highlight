package com.highlight.ai;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.highlight.entity.TimeOfDay;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * One entry of a scene call: a scene, or, when {@code narrative} is false, text that belongs to no scene. Such text has
 * an entry of its own so that the entries cover the whole excerpt.
 */
public record ExtractedScene(
		@JsonPropertyDescription("True for a scene of the story; false for non-narrative text: title page, copyright "
								 + "notice, dedication, epigraph, preface, author or editor note, table of contents")
		boolean narrative,
		@JsonPropertyDescription("First 10-20 words of the scene, copied from the excerpt character for character")
		String startQuote,
		@JsonPropertyDescription("Last 10-20 words of the scene, copied from the excerpt character for character")
		String endQuote,
		@JsonPropertyDescription("Number of the chapter the scene starts in, from the nearest [[CHAPTER n: ...]] marker "
								 + "before its start")
		int chapter,
		@JsonPropertyDescription("True only for the first scene when it goes on with the scene previous_text ends in, "
								 + "even in a new chapter; false when previous_text is none")
		boolean continuesPrevious,
		@JsonPropertyDescription("What happens, in English, 1-2 sentences")
		String summary,
		@JsonPropertyDescription("True when characters speak to each other in the scene")
		boolean hasDialog,
		@JsonPropertyDescription("Named characters physically present in the scene")
		List<ScenePresence> characters,
		@JsonPropertyDescription("Short specific place name in English, e.g. 'Longbourn drawing room'; reuse a "
								 + "known location name exactly when it is the same place")
		String location,
		@JsonPropertyDescription("Visual description of the place in English as the text gives it; empty when the "
								 + "text describes nothing")
		String locationDescription,
		@JsonPropertyDescription("Exact sentence describing the place, copied from the excerpt; empty when none")
		String locationQuote,
		TimeOfDay timeOfDay,
		@JsonPropertyDescription("Time reference from the text, e.g. 'the next morning', 'that winter'; empty when none")
		String timeMarker,
		@JsonPropertyDescription("True for flashbacks, dreams, visions or another world, i.e. outside the main "
								 + "timeline and place of the story")
		boolean timelineShift,
		@JsonPropertyDescription("What the shift is, e.g. 'flashback to her childhood'; empty when no shift")
		String timelineNote) {

	/**
	 * This scene going on with the text of {@code next}: it ends where {@code next} ends.
	 */
	public ExtractedScene continuedBy(ExtractedScene next) {
		return new ExtractedScene(narrative, startQuote, next.endQuote(), chapter, continuesPrevious,
				Stream.of(summary, next.summary()).filter(text -> text != null && !text.isBlank())
						.collect(Collectors.joining(" ")),
				hasDialog || next.hasDialog(),
				Stream.concat(characters.stream(), next.characters().stream()).toList(),
				firstNonBlank(location, next.location()), firstNonBlank(locationDescription, next.locationDescription()),
				firstNonBlank(locationQuote, next.locationQuote()), timeOfDay, timeMarker, timelineShift, timelineNote);
	}

	private static String firstNonBlank(String first, String second) {
		return first == null || first.isBlank() ? second : first;
	}
}
