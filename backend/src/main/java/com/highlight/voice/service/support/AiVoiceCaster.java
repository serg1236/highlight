package com.highlight.voice.service.support;

import com.highlight.entity.CharacterSex;
import com.highlight.voice.ai.CastingSubject;
import com.highlight.voice.ai.LibraryVoice;
import com.highlight.voice.ai.VoiceCastingClient;
import com.highlight.voice.ai.VoiceChoices;
import com.highlight.voice.ai.VoiceSearch;
import com.highlight.voice.ai.VoiceSearchPlan;
import com.highlight.voice.ai.VoiceLibraryClient;
import com.highlight.voice.config.VoiceProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Chooses voices from the ElevenLabs voice library with Claude, for one character or several of a book at once:
 * Claude plans searches from what the book says about each character, the library is searched, and Claude chooses
 * among the found voices by their descriptions. The narrator's voice, voices of the book's other characters and the
 * voice being replaced are never offered, and no two characters of one batch get the same voice. The chosen voice
 * is added to the ElevenLabs account and saved on the character.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AiVoiceCaster {

	static final Set<String> GENDERS = Set.of("male", "female", "neutral");

	static final Set<String> AGES = Set.of("young", "middle_aged", "old");

	private final VoiceCastingStore store;

	private final VoiceCastingClient castingClient;

	private final VoiceLibraryClient libraryClient;

	private final VoiceProperties properties;

	/**
	 * A character Claude gives no valid voice is left uncast and logged.
	 *
	 * @return the voice id given to each character cast now, by character id
	 * @throws com.highlight.ai.ExtractionException            when a Claude call fails
	 * @throws com.highlight.voice.ai.VoiceLibraryException when an ElevenLabs call fails
	 */
	public Map<Long, String> cast(Long bookId, List<CastingRequest> requests) {
		var batch = store.load(bookId, requests);
		var input = batch.input();
		if (input.characters().isEmpty()) {
			return Map.of();
		}
		var plan = castingClient.planSearches(input).result();
		var candidates = new LinkedHashMap<Long, List<LibraryVoice>>();
		for (var subject : input.characters()) {
			var excluded = new HashSet<>(batch.usedByOthers());
			excluded.add(properties.narratorVoiceId());
			var current = batch.currentVoices().get(subject.characterId());
			if (current != null) {
				excluded.add(current);
			}
			candidates.put(subject.characterId(), candidates(subject, searchesOf(plan, subject), excluded));
		}
		var offered = candidates.entrySet().stream()
				.filter(entry -> !entry.getValue().isEmpty())
				.collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
		if (offered.isEmpty()) {
			log.warn("No library voices found to cast: bookId={}, characters={}", bookId, candidates.keySet());
			return Map.of();
		}
		var choices = castingClient.choose(input, offered).result();
		return assign(input.characters(), offered, choices);
	}

	private Map<Long, String> assign(List<CastingSubject> subjects, Map<Long, List<LibraryVoice>> offered,
									 VoiceChoices choices) {
		var subjectsById = subjects.stream()
				.collect(Collectors.toMap(CastingSubject::characterId, Function.identity()));
		var taken = new HashSet<String>();
		var cast = new HashMap<Long, String>();
		for (var choice : choices.choices() == null ? List.<VoiceChoices.Choice>of() : choices.choices()) {
			var subject = subjectsById.get(choice.characterId());
			var voice = subject == null || cast.containsKey(subject.characterId()) ? null
					: offered.getOrDefault(subject.characterId(), List.of()).stream()
							.filter(candidate -> candidate.voiceId().equals(choice.voiceId()))
							.findFirst()
							.orElse(null);
			if (voice == null || !taken.add(voice.voiceId())) {
				log.warn("Voice choice rejected: characterId={}, voiceId={}", choice.characterId(), choice.voiceId());
				continue;
			}
			var accountVoiceId = voice.addedByUser() ? voice.voiceId() : libraryClient.addToAccount(voice);
			store.assign(subject.characterId(), new CastVoice(accountVoiceId, voice.name(), description(voice),
					blankToNull(choice.reason()), subject.prompt(), blankToNull(choice.greeting())));
			cast.put(subject.characterId(), accountVoiceId);
		}
		subjects.stream()
				.filter(subject -> !cast.containsKey(subject.characterId()))
				.forEach(subject -> log.warn("Character left without a chosen voice: characterId={}",
						subject.characterId()));
		return cast;
	}

	private static List<VoiceSearchPlan.Search> searchesOf(VoiceSearchPlan plan, CastingSubject subject) {
		if (plan.characters() == null) {
			return List.of();
		}
		return plan.characters().stream()
				.filter(entry -> entry.characterId() == subject.characterId())
				.flatMap(entry -> entry.searches() == null ? Stream.empty() : entry.searches().stream())
				.toList();
	}

	/**
	 * Voices of the planned searches in order, without duplicates and excluded voices. While they are fewer than
	 * {@code minCandidates}, looser searches add more: the first planned search without its text (gender and age),
	 * then by gender alone. Specific matches stay first.
	 */
	private List<LibraryVoice> candidates(CastingSubject subject, List<VoiceSearchPlan.Search> planned,
										  Set<String> excluded) {
		var found = new LinkedHashMap<String, LibraryVoice>();
		var searches = new ArrayList<VoiceSearch>();
		planned.forEach(search -> searches.add(toSearch(search, subject.sex())));
		for (var search : searches) {
			collect(search, excluded, found);
			if (found.size() >= properties.casting().maxCandidates()) {
				break;
			}
		}
		var looser = new ArrayList<VoiceSearch>();
		if (!searches.isEmpty()) {
			looser.add(searches.getFirst().withoutText());
			looser.add(searches.getFirst().byGenderOnly());
		}
		looser.add(new VoiceSearch(null, gender(subject.sex()), null, null, properties.casting().searchPageSize()));
		for (var search : looser.stream().distinct().filter(search -> !searches.contains(search)).toList()) {
			if (found.size() >= properties.casting().minCandidates()) {
				break;
			}
			collect(search, excluded, found);
		}
		return found.values().stream().limit(properties.casting().maxCandidates()).toList();
	}

	private void collect(VoiceSearch search, Set<String> excluded, Map<String, LibraryVoice> found) {
		libraryClient.search(search).stream()
				.filter(voice -> voice.voiceId() != null && !excluded.contains(voice.voiceId()))
				.forEach(voice -> found.putIfAbsent(voice.voiceId(), voice));
	}

	private VoiceSearch toSearch(VoiceSearchPlan.Search search, CharacterSex sex) {
		var gender = normalized(search.gender());
		var age = normalized(search.age());
		return new VoiceSearch(blankToNull(search.search()),
				GENDERS.contains(gender) ? gender : gender(sex),
				AGES.contains(age) ? age : null,
				blankToNull(normalized(search.accent())),
				properties.casting().searchPageSize());
	}

	private static String gender(CharacterSex sex) {
		return switch (sex == null ? CharacterSex.UNDEFINED : sex) {
			case MALE -> "male";
			case FEMALE -> "female";
			case UNDEFINED -> null;
		};
	}

	private static String normalized(String value) {
		return value == null ? null : value.strip().toLowerCase(Locale.ROOT).replace(' ', '_').replace('-', '_');
	}

	/**
	 * The voice's own description, else its labels.
	 */
	private static String description(LibraryVoice voice) {
		if (voice.description() != null && !voice.description().isBlank()) {
			return voice.description().strip();
		}
		var labels = Stream.of(voice.gender(), voice.age(), voice.accent(), voice.descriptive())
				.filter(label -> label != null && !label.isBlank())
				.collect(Collectors.joining(", "));
		return labels.isEmpty() ? null : labels;
	}

	private static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value.strip();
	}
}
