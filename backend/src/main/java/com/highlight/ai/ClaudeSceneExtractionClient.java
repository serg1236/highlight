package com.highlight.ai;

import com.highlight.ai.WorldSynthesisInput.LocationSummary;
import com.highlight.config.AnthropicProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Claude implementation of scene extraction and world synthesis, using structured outputs.
 */
@Component
@RequiredArgsConstructor
public class ClaudeSceneExtractionClient implements SceneExtractionClient {

	static final String SCENE_PROMPT = """
			You split novel excerpts into scenes and collect evidence about the story's setting. The results \
			drive a comic illustration pipeline: every scene gets its own background picture, so a missed scene \
			is a missed background. Report every scene, but never invent events or details.
			
			Scenes:
			- A scene is continuous action in one place and time. Start a new scene whenever the place changes \
			(another room, going outside, getting into or out of a vehicle, arriving somewhere), time jumps, or \
			the narration switches to other characters. A typical chapter has several scenes.
			- A chapter break alone does not end a scene. When the next chapter goes straight on in the same \
			place and time with the same people, such as a conversation or a cliffhanger resolved at once, report \
			one scene whose startQuote is before the [[CHAPTER n: ...]] marker and whose endQuote is after it. \
			Start a new scene at the marker when the new chapter opens elsewhere, later or with other people, and \
			when you are unsure. Most chapters open a new scene.
			- A passage that summarizes a longer period is one scene only while it stays in one place; when the \
			summary moves between places, split it.
			- Every chapter that contains narration is covered by at least one scene, its own or one that goes on \
			from the chapter before.
			- Non-narrative text (title page, copyright notice, dedication, epigraph, preface, author or editor note, \
			table of contents) gets an entry of its own with narrative false, the quotes, the chapter and a short \
			summary; leave the other fields empty or false. It is never the end of your work: narration usually \
			follows it, so go on with the next entry. Never mix it with a scene.
			- A narrator's account of their own life, a letter, a diary or a story told by a character is narration.
			- The entries cover the excerpt in reading order from its first line to its last, without gaps or \
			overlaps. Do not stop early.
			- startQuote and endQuote: copy the first and last 10-20 words of the scene exactly, in the \
			original language, character for character. Never include a [[CHAPTER n: ...]] marker or a chapter \
			heading in them.
			- chapter: the number of the chapter the scene starts in.
			- previous_text is the end of the book text before the excerpt. Use it only to set continuesPrevious: \
			never report scenes, clues or quotes from it.
			- continuesPrevious: true only for the first scene, when it goes on with the scene previous_text ends \
			in: same place, time and people, also when the excerpt opens with a new chapter. Always false when \
			previous_text is none.
			- characters: only named people physically present. If the person is in the known characters list, \
			use that exact name. speaks is true when they have at least one line of dialog.
			- location: a short, specific place name, always in English even when the book is in another \
			language (e.g. "Björn's apartment", "office meeting room"). If the place is in the known locations \
			list, use that exact name.
			- locationDescription: what the text says the place looks like, in English. Leave it empty when the \
			text describes nothing; never invent details.
			- locationQuote: the sentence that describes the place, copied exactly; empty when none.
			- summary, timeMarker and timelineNote are in English.
			- timeOfDay: UNKNOWN unless the text makes it clear.
			- timelineShift: true for flashbacks, dreams, visions or scenes in another world.
			
			Setting clues:
			- Up to 8 of the strongest pieces of evidence in the excerpt about when and where the story is set: \
			PERIOD (dates, historical events, era markers), REGION (countries, cities, cultures), TECHNOLOGY \
			(transport, communication, weapons, lighting), MAGIC (spells, supernatural beings), CUSTOM (social \
			rules, forms of address), CLOTHING (fashions in general, not one character's outfit), ARCHITECTURE \
			(buildings, interiors).
			- description in English; quote copied exactly; chapter from the nearest [[CHAPTER n: ...]] marker.
			- Return an empty list when the excerpt has no such evidence.
			""";

	static final String WORLD_PROMPT = """
			You describe the world of a novel for an illustration pipeline, from evidence extracted from the \
			whole book: setting clues with quotes, and the locations its scenes use.
			
			- Base every field on the clues. You may use general knowledge to turn a period and region into \
			typical clothing, architecture and light, but never contradict a clue.
			- realism: REALISTIC unless the clues show magic, the supernatural or speculative technology. MIXED \
			when the story moves between our world and another.
			- period: as concrete as the evidence allows (decade or century, era name). periodSource is CITED \
			only when a clue states the period or a datable event; otherwise INFERRED.
			- clothingNorms: typical dress by class, gender and age in this world.
			- promptLine: at most 40 words an image prompt can use as-is: period, place, typical dress and \
			architecture. No character names, no plot, no art style.
			- locations: one entry per real place, referred to by id. Put every given id in exactly one entry's \
			ids, the id with the clearest name first; merge locations whose names clearly mean the same place \
			("Netherfield", "Netherfield Park"). Add no new places and never repeat the names. \
			visualDescription combines the given descriptions with what is typical for the setting.
			""";

	private static final String UNKNOWN = "unknown";

	private static final String NONE = "none";

	private static final Pattern CHAPTER_MARKER = Pattern.compile("^\\[\\[CHAPTER (\\d+):", Pattern.MULTILINE);

	private static final Pattern WHITESPACE = Pattern.compile("\\s+");

	/**
	 * Words of the excerpt's end repeated after it, so the model knows where its last entry must arrive.
	 */
	private static final int CLOSING_WORDS = 15;

	private final ClaudeStructuredCaller caller;

	private final AnthropicProperties properties;

	@Override
	public ExtractionResponse<ChunkScenes> extractScenes(String chunkText, String previousText,
														 List<RosterEntry> knownCharacters,
														 List<String> knownLocations) {
		var userMessage = "Known characters:\n" + PromptFormat.roster(knownCharacters)
						  + "\n\nKnown locations:\n" + PromptFormat.bullets(knownLocations)
						  + "\n\n<previous_text>\n" + (previousText.isBlank() ? NONE : previousText) + "\n</previous_text>"
						  + "\n\n<excerpt>\n" + chunkText + "</excerpt>\n\n" + closingReminder(chunkText);
		return caller.call(SCENE_PROMPT, userMessage, ChunkScenes.class, properties.effort().scene());
	}

	@Override
	public ExtractionResponse<WorldSynthesis> synthesizeWorld(WorldSynthesisInput input) {
		var clues = input.clues().stream()
				.map(clue -> "[" + clue.category() + "] " + clue.description() + " | quote: " + clue.quote())
				.toList();
		var locations = IntStream.range(0, input.locations().size())
				.mapToObj(id -> formatLocation(id, input.locations().get(id)))
				.toList();
		var userMessage = "Title: " + valueOrUnknown(input.title())
						  + "\nAuthor: " + valueOrUnknown(input.author())
						  + "\n\nSetting clues:\n" + PromptFormat.bullets(clues)
						  + "\n\nLocations:\n" + PromptFormat.bullets(locations);
		return caller.call(WORLD_PROMPT, userMessage, WorldSynthesis.class, properties.effort().scene());
	}

	private static String closingReminder(String chunkText) {
		var chapters = CHAPTER_MARKER.matcher(chunkText).results()
				.map(marker -> marker.group(1))
				.distinct()
				.collect(Collectors.joining(", "));
		var words = WHITESPACE.split(chunkText.strip());
		var closingWords = String.join(" ",
				Arrays.copyOfRange(words, Math.max(0, words.length - CLOSING_WORDS), words.length));
		return "Report the whole excerpt, from its first line to its last."
			   + (chapters.isEmpty() ? "" : " Chapters to cover: " + chapters + ".")
			   + " Your last entry must reach the excerpt's end: \"" + closingWords + "\"";
	}

	private static String formatLocation(int id, LocationSummary location) {
		return "id=" + id
			   + " | name: " + location.name()
			   + (location.descriptions().isEmpty() ? "" : " | descriptions: " + String.join("; ", location.descriptions()));
	}

	private static String valueOrUnknown(String value) {
		return value == null || value.isBlank() ? UNKNOWN : value;
	}
}
