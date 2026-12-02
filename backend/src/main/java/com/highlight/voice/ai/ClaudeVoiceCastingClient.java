package com.highlight.voice.ai;

import com.highlight.ai.ClaudeStructuredCaller;
import com.highlight.ai.ExtractionResponse;
import com.highlight.ai.PortraitDescriptionInput.SettingSummary;
import com.highlight.voice.config.VoiceProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Claude implementation of voice casting, on the casting model with structured outputs. Claude never hears a voice:
 * it plans searches from what the book says about each character and chooses by the library's descriptions. The
 * book's title and author are never sent.
 */
@Component
@RequiredArgsConstructor
public class ClaudeVoiceCastingClient implements VoiceCastingClient {

	static final String SEARCH_PROMPT = """
			You cast voices for the characters of a novel that is read aloud. You get the book's language and \
			setting, and for each character their name, sex, what the book says about their appearance and role, \
			sometimes lines they say, and sometimes the user's wish for the voice. Plan searches of the ElevenLabs \
			voice library for each character.

			- Give 1 to 3 searches per character, most specific first. search is 1 or 2 English words that a voice \
			description would contain: a timbre, manner or kind of character, e.g. "raspy", "gruff", "soft", \
			"villain" or "storyteller". Library descriptions rarely repeat a phrase, so never write a phrase or a \
			name.
			- gender: male or female from the character's sex; neutral or empty for UNDEFINED or a being without one.
			- age: young, middle_aged or old when the book suggests it; otherwise empty.
			- The user's wish wins over the book when they conflict.
			- accent: only when the user's wish names an accent; otherwise empty. Never filter by the book's \
			language: every voice speaks every language.
			""";

	static final String CHOICE_PROMPT = """
			You cast voices for the characters of a novel that is read aloud. You get the book's language and \
			setting, the characters (name, sex, appearance, role, sometimes lines they say and the user's wish for \
			the voice) and, per character, candidate voices from the ElevenLabs voice library with their \
			descriptions. You cannot hear the voices; choose by the descriptions.

			- Choose one voice per character from that character's own candidates, copying its voice_id exactly.
			- Match sex, apparent age, temperament and social role; the user's wish wins over the book.
			- Never give two characters the same voice.
			- Every voice speaks every language: a candidate's own language is only a tie-breaker, never a reason \
			to reject it. Its accent carries over only when its language is the book's language, so an accent \
			matters only then.
			- reason: one English sentence on why the voice fits.
			- greeting: the character introducing themselves in the book's language, as in "Hi! My name is \
			<full name>.", with the full name inflected as that language requires. Use English when the language \
			is unknown.
			""";

	private static final int MAX_DESCRIPTION = 240;

	private static final String UNKNOWN = "unknown";

	private static final String NONE = "(none)";

	private final ClaudeStructuredCaller caller;

	private final VoiceProperties properties;

	@Override
	public ExtractionResponse<VoiceSearchPlan> planSearches(VoiceCastingInput input) {
		var userMessage = context(input) + "\n\nCharacters:\n" + input.characters().stream()
				.map(ClaudeVoiceCastingClient::character)
				.collect(Collectors.joining("\n\n"));
		return caller.callWithRefusalFallback(properties.casting().model(), SEARCH_PROMPT, userMessage,
				VoiceSearchPlan.class, properties.casting().effort());
	}

	@Override
	public ExtractionResponse<VoiceChoices> choose(VoiceCastingInput input, Map<Long, List<LibraryVoice>> candidates) {
		var userMessage = context(input) + "\n\nCharacters:\n" + input.characters().stream()
				.map(subject -> character(subject) + "\nCandidates:\n"
								+ candidates(candidates.getOrDefault(subject.characterId(), List.of())))
				.collect(Collectors.joining("\n\n"));
		return caller.callWithRefusalFallback(properties.casting().model(), CHOICE_PROMPT, userMessage,
				VoiceChoices.class, properties.casting().effort());
	}

	private static String context(VoiceCastingInput input) {
		return "Book language: " + valueOrUnknown(input.language()) + "\nSetting: " + setting(input.setting());
	}

	private static String setting(SettingSummary setting) {
		if (setting == null) {
			return UNKNOWN;
		}
		return "realism " + setting.realism() + "; period " + valueOrUnknown(setting.period()) + "; region "
			   + valueOrUnknown(setting.region());
	}

	private static String character(CastingSubject subject) {
		return "## Character id " + subject.characterId()
			   + "\nName: " + subject.name()
			   + (subject.aliases().isEmpty() ? "" : "\nAlso called: " + String.join(", ", subject.aliases()))
			   + "\nSex: " + subject.sex()
			   + "\nAppearance:\n" + bullets(subject.appearance())
			   + "\nRole:\n" + bullets(subject.role())
			   + (subject.sampleLines().isEmpty() ? "" : "\nLines they say:\n" + bullets(subject.sampleLines()))
			   + (subject.prompt() == null ? "" : "\nUser's wish for the voice: " + subject.prompt());
	}

	private static String candidates(List<LibraryVoice> voices) {
		if (voices.isEmpty()) {
			return NONE;
		}
		return voices.stream()
				.map(voice -> "- voice_id " + voice.voiceId()
							  + " | " + valueOrUnknown(voice.name())
							  + " | " + labels(voice)
							  + " | " + truncate(voice.description()))
				.collect(Collectors.joining("\n"));
	}

	private static String labels(LibraryVoice voice) {
		var labels = Stream.of(voice.gender(), voice.age(), voice.accent(),
						voice.language() == null ? null : "language " + voice.language(), voice.descriptive(),
						voice.useCase())
				.filter(label -> label != null && !label.isBlank())
				.collect(Collectors.joining(", "));
		return labels.isEmpty() ? "no labels" : labels;
	}

	private static String bullets(List<String> items) {
		if (items.isEmpty()) {
			return NONE;
		}
		return items.stream().map(item -> "- " + item).collect(Collectors.joining("\n"));
	}

	private static String truncate(String description) {
		if (description == null || description.isBlank()) {
			return "no description";
		}
		var oneLine = description.strip().replaceAll("\\s+", " ");
		return oneLine.length() <= MAX_DESCRIPTION ? oneLine : oneLine.substring(0, MAX_DESCRIPTION) + "…";
	}

	private static String valueOrUnknown(String value) {
		return value == null || value.isBlank() ? UNKNOWN : value;
	}
}
