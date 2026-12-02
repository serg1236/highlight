package com.highlight.voice.service.support;

import com.highlight.entity.BookCharacter;
import com.highlight.voice.dto.CharacterVoiceDto;

/**
 * Maps a character's voice to its DTO.
 */
public final class CharacterVoices {

	private CharacterVoices() {
	}

	/**
	 * @return null when the character has no voice
	 */
	public static CharacterVoiceDto toDto(BookCharacter character) {
		if (character.getVoiceId() == null) {
			return null;
		}
		return CharacterVoiceDto.builder()
				.voiceId(character.getVoiceId())
				.name(character.getVoiceName())
				.description(character.getVoiceDescription())
				.reason(character.getVoiceReason())
				.prompt(character.getVoicePrompt())
				.sampleUrl("/api/characters/" + character.getId() + "/voice/sample?v=" + character.getVoiceId())
				.build();
	}
}
