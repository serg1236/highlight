package com.highlight.voice.service.support;

import com.highlight.ai.PortraitDescriptionInput.SettingSummary;
import com.highlight.entity.Book;
import com.highlight.entity.BookCharacter;
import com.highlight.entity.CharacterAlias;
import com.highlight.entity.CharacterObservation;
import com.highlight.entity.ObservationKind;
import com.highlight.repository.BookCharacterRepository;
import com.highlight.repository.BookRepository;
import com.highlight.repository.BookSettingRepository;
import com.highlight.service.support.ImageStorage;
import com.highlight.voice.ai.CastingSubject;
import com.highlight.voice.ai.VoiceCastingInput;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Reads what voice casting needs about a book's characters, and saves the chosen voices, each in its own short
 * transaction, so no transaction stays open during the Claude and ElevenLabs calls.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class VoiceCastingStore {

	static final int MAX_TRAITS = 12;

	private final BookRepository bookRepository;

	private final BookSettingRepository settingRepository;

	private final BookCharacterRepository characterRepository;

	private final ImageStorage storage;

	/**
	 * The requested characters still to cast (deleted ones, and ones that already have a voice and are not to be
	 * replaced, are left out), with the voices they must not get.
	 */
	@Transactional(readOnly = true)
	public CastingBatch load(Long bookId, List<CastingRequest> requests) {
		var byId = requests.stream()
				.collect(Collectors.toMap(CastingRequest::characterId, Function.identity(), (first, second) -> first));
		var bookCharacters = characterRepository.findAllByBookId(bookId);
		var toCast = bookCharacters.stream()
				.filter(character -> byId.containsKey(character.getId()))
				.filter(character -> character.getVoiceId() == null || byId.get(character.getId()).replaceCurrent())
				.toList();
		var castIds = toCast.stream().map(BookCharacter::getId).collect(Collectors.toSet());
		var usedByOthers = bookCharacters.stream()
				.filter(character -> !castIds.contains(character.getId()))
				.map(BookCharacter::getVoiceId)
				.filter(Objects::nonNull)
				.collect(Collectors.toCollection(HashSet::new));
		var currentVoices = new HashMap<Long, String>();
		toCast.stream()
				.filter(character -> character.getVoiceId() != null)
				.forEach(character -> currentVoices.put(character.getId(), character.getVoiceId()));
		var subjects = toCast.stream().map(character -> subject(character, byId.get(character.getId()))).toList();
		var input = new VoiceCastingInput(bookRepository.findById(bookId).map(Book::getLanguage).orElse(null),
				setting(bookId), subjects);
		return new CastingBatch(input, currentVoices, usedByOthers);
	}

	/**
	 * Saves the voice and forgets the old voice's sample. Does nothing when the character was deleted meanwhile.
	 */
	@Transactional
	public void assign(Long characterId, CastVoice voice) {
		characterRepository.findById(characterId).ifPresent(character -> {
			var oldSample = character.getVoiceSampleFile();
			character.clearVoice();
			character.setVoiceId(voice.voiceId());
			character.setVoiceName(voice.name());
			character.setVoiceDescription(voice.description());
			character.setVoiceReason(voice.reason());
			character.setVoicePrompt(voice.prompt());
			character.setVoiceGreeting(voice.greeting());
			if (oldSample != null) {
				storage.delete(character.getBookId(), oldSample);
			}
			log.info("Character voice chosen: characterId={}, bookId={}, voiceId={}, voice={}, prompt={}",
					characterId, character.getBookId(), voice.voiceId(), voice.name(), voice.prompt());
		});
	}

	private static CastingSubject subject(BookCharacter character, CastingRequest request) {
		return new CastingSubject(character.getId(), character.getCanonicalName(),
				character.getAliases().stream().map(CharacterAlias::getAlias).toList(), character.getSex(),
				traits(character.getObservations(), ObservationKind.APPEARANCE),
				traits(character.getObservations(), ObservationKind.ROLE),
				request.sampleLines() == null ? List.of() : request.sampleLines(),
				request.prompt() == null || request.prompt().isBlank() ? null : request.prompt().strip());
	}

	/**
	 * Lasting traits only: a passing state (an injury, torn clothes) says nothing about the voice.
	 */
	private static List<String> traits(Collection<CharacterObservation> observations, ObservationKind kind) {
		return observations.stream()
				.filter(observation -> observation.getKind() == kind && !observation.isTemporary())
				.map(CharacterObservation::getDescription)
				.distinct()
				.limit(MAX_TRAITS)
				.toList();
	}

	private SettingSummary setting(Long bookId) {
		return settingRepository.findById(bookId)
				.map(setting -> new SettingSummary(setting.getRealism(), setting.getPeriod(), setting.getRegion(),
						setting.getClothingNorms(), setting.getPromptLine()))
				.orElse(null);
	}

	/**
	 * @param currentVoices the voice each character being replaced has now, by character id
	 * @param usedByOthers  voices of the book's other characters
	 */
	public record CastingBatch(VoiceCastingInput input, Map<Long, String> currentVoices, Set<String> usedByOthers) {
	}
}
