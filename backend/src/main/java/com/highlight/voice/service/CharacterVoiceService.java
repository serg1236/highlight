package com.highlight.voice.service;

import com.highlight.voice.dto.AudioClipContent;
import com.highlight.voice.dto.CharacterVoiceDto;

/**
 * A character's voice: chosen by Claude from the voice library, removed, and heard through a test phrase.
 */
public interface CharacterVoiceService {

	/**
	 * Chooses a voice for the character, a different one when it has a voice already. Takes up to a minute.
	 *
	 * @param prompt what the voice should be like; null or blank to choose from what the book says alone
	 */
	CharacterVoiceDto choose(Long characterId, String prompt);

	/**
	 * Removes the character's voice. Its comic clips go out of date and the next voicing of a comic casts it anew.
	 */
	void delete(Long characterId);

	/**
	 * The character introducing themselves in their voice, synthesized on first use and kept.
	 */
	AudioClipContent sample(Long characterId);
}
