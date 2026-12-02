package com.highlight.voice.service.support;

import com.highlight.entity.BookCharacter;
import com.highlight.entity.CharacterSex;
import com.highlight.repository.BookCharacterRepository;
import com.highlight.voice.config.VoiceProperties;
import com.highlight.voice.config.VoiceProperties.Voice;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Picks who speaks with which voice. A character Claude could not choose a voice for ({@link AiVoiceCaster}) is
 * cast from the voice pool of its sex, and keeps that voice in every comic of the book until it is replaced. Casting prefers the pool voice the fewest other characters of the book already have, so
 * characters of one book sound different until the pool runs out. Speakers outside the character catalogue get a
 * neutral voice chosen by their name, and narration the narrator's voice.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class VoiceCaster {

	private final BookCharacterRepository characterRepository;

	private final VoiceProperties properties;

	/**
	 * Voices the given characters already have; characters not cast yet, and deleted ones, are left out.
	 */
	public Map<Long, String> currentVoices(Collection<Long> characterIds) {
		return characterRepository.findAllById(distinct(characterIds)).stream()
				.filter(character -> character.getVoiceId() != null)
				.collect(Collectors.toMap(BookCharacter::getId, BookCharacter::getVoiceId));
	}

	/**
	 * Voices of the given characters, casting and saving a voice for each one that has none yet. Ids of deleted
	 * characters are left out.
	 */
	@Transactional
	public Map<Long, String> castVoices(Long bookId, Collection<Long> characterIds) {
		var characters = characterRepository.findAllById(distinct(characterIds));
		if (characters.stream().anyMatch(character -> character.getVoiceId() == null)) {
			var usage = characterRepository.findAllByBookId(bookId).stream()
					.map(BookCharacter::getVoiceId)
					.filter(Objects::nonNull)
					.collect(Collectors.groupingBy(Function.identity(), HashMap::new, Collectors.counting()));
			characters.stream()
					.filter(character -> character.getVoiceId() == null)
					.sorted(Comparator.comparing(BookCharacter::getId))
					.forEach(character -> cast(character, usage));
		}
		return characters.stream().collect(Collectors.toMap(BookCharacter::getId, BookCharacter::getVoiceId));
	}

	/**
	 * A neutral voice for a speaker outside the character catalogue; the same name always gets the same voice. Null
	 * when no neutral voice is configured (speech is off).
	 */
	public String voiceOfUnknown(String speakerName) {
		var pool = properties.voices().neutral();
		if (pool.isEmpty()) {
			return null;
		}
		var key = speakerName == null ? "" : speakerName.strip().toLowerCase(Locale.ROOT);
		return pool.get(Math.floorMod(key.hashCode(), pool.size())).id();
	}

	public String narratorVoice() {
		return properties.narratorVoiceId();
	}

	private static List<Long> distinct(Collection<Long> characterIds) {
		return characterIds.stream().filter(Objects::nonNull).distinct().toList();
	}

	private void cast(BookCharacter character, Map<String, Long> usage) {
		var pool = pool(character.getSex());
		var voice = pool.stream()
				.min(Comparator.comparingLong(candidate -> usage.getOrDefault(candidate.id(), 0L)))
				.orElseThrow();
		character.setVoiceId(voice.id());
		character.setVoiceName(voice.name());
		usage.merge(voice.id(), 1L, Long::sum);
		log.info("Character voice cast: characterId={}, bookId={}, sex={}, voiceId={}, voice={}", character.getId(),
				character.getBookId(), character.getSex(), voice.id(), voice.name());
	}

	private List<Voice> pool(CharacterSex sex) {
		return switch (sex == null ? CharacterSex.UNDEFINED : sex) {
			case MALE -> properties.voices().male();
			case FEMALE -> properties.voices().female();
			case UNDEFINED -> properties.voices().neutral();
		};
	}
}
