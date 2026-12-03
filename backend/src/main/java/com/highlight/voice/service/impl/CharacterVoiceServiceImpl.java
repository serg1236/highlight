package com.highlight.voice.service.impl;

import com.highlight.entity.BookCharacter;
import com.highlight.exception.ConflictException;
import com.highlight.exception.ResourceNotFoundException;
import com.highlight.repository.BookCharacterRepository;
import com.highlight.service.support.ArchivedBookGuard;
import com.highlight.service.support.ImageStorage;
import com.highlight.voice.ai.SpeechSynthesisClient;
import com.highlight.voice.ai.VoiceCastingException;
import com.highlight.voice.config.VoiceProperties;
import com.highlight.voice.dto.AudioClipContent;
import com.highlight.voice.dto.CharacterVoiceDto;
import com.highlight.voice.service.CharacterVoiceService;
import com.highlight.voice.service.support.AiVoiceCaster;
import com.highlight.voice.service.support.CastingRequest;
import com.highlight.voice.service.support.CharacterVoices;
import com.highlight.voice.service.support.NarrationSegments;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class CharacterVoiceServiceImpl implements CharacterVoiceService {

	static final String CASTING_OFF = "Choosing voices is not configured; set ELEVENLABS_API_KEY and "
									  + "VOICE_CASTING_ENABLED";

	private static final String SAMPLE_MIME_TYPE = "audio/mpeg";

	private static final int SAMPLE_HASH_LENGTH = 8;

	private final BookCharacterRepository characterRepository;

	private final AiVoiceCaster aiVoiceCaster;

	private final SpeechSynthesisClient speechClient;

	private final ImageStorage storage;

	private final VoiceProperties properties;

	private final ArchivedBookGuard archivedBookGuard;

	@Override
	public CharacterVoiceDto choose(Long characterId, String prompt) {
		if (!properties.castingEnabled()) {
			throw new ConflictException(CASTING_OFF);
		}
		var character = requireCharacter(characterId);
		archivedBookGuard.requireNotArchived(character.getBookId());
		var cast = aiVoiceCaster.cast(character.getBookId(),
				List.of(new CastingRequest(characterId, prompt, List.of(), true)));
		if (!cast.containsKey(characterId)) {
			throw new VoiceCastingException("No library voice fits " + character.getCanonicalName()
											+ "; try describing the voice differently");
		}
		return CharacterVoices.toDto(requireCharacter(characterId));
	}

	@Override
	@Transactional
	public void delete(Long characterId) {
		var character = requireCharacter(characterId);
		archivedBookGuard.requireNotArchived(character.getBookId());
		var oldVoice = character.getVoiceId();
		if (character.getVoiceSampleFile() != null) {
			storage.delete(character.getBookId(), character.getVoiceSampleFile());
		}
		character.clearVoice();
		log.info("Character voice removed: characterId={}, bookId={}, voiceId={}", characterId,
				character.getBookId(), oldVoice);
	}

	/**
	 * Synchronized, so two first plays of one sample cannot synthesize it twice.
	 */
	@Override
	@Transactional
	public synchronized AudioClipContent sample(Long characterId) {
		var character = requireCharacter(characterId);
		if (character.getVoiceId() == null) {
			throw new ResourceNotFoundException("Character " + characterId + " has no voice");
		}
		if (character.getVoiceSampleFile() != null) {
			return new AudioClipContent(storage.read(character.getBookId(), character.getVoiceSampleFile()),
					SAMPLE_MIME_TYPE);
		}
		if (!properties.enabled()) {
			throw new ConflictException(NarrationServiceImpl.NOT_CONFIGURED);
		}
		var text = greeting(character);
		var speech = speechClient.synthesize(character.getVoiceId(), text, null);
		var hash = NarrationSegments.hash(character.getVoiceId(), speechClient.model(), null, text)
				.substring(0, SAMPLE_HASH_LENGTH);
		var fileName = storage.store(character.getBookId(), "char_" + characterId + "_voice_" + hash, speech.bytes(),
				speech.mimeType());
		character.setVoiceSampleFile(fileName);
		log.info("Voice sample synthesized: characterId={}, voiceId={}, characters={}", characterId,
				character.getVoiceId(), speech.characters());
		return new AudioClipContent(speech.bytes(), speech.mimeType());
	}

	private String greeting(BookCharacter character) {
		var greeting = character.getVoiceGreeting();
		return greeting != null && !greeting.isBlank() ? greeting
				: properties.defaultGreeting().formatted(character.getCanonicalName());
	}

	private BookCharacter requireCharacter(Long characterId) {
		return characterRepository.findById(characterId)
				.orElseThrow(() -> new ResourceNotFoundException("Character " + characterId + " not found"));
	}
}
