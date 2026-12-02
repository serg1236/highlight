package com.highlight.voice.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CharacterVoiceDto {

	/**
	 * ElevenLabs voice id.
	 */
	private String voiceId;

	private String name;

	/**
	 * What the voice sounds like, from the voice library; null when unknown.
	 */
	private String description;

	/**
	 * Why Claude chose the voice; null for a voice cast from the configured pools.
	 */
	private String reason;

	/**
	 * The user's wish the voice was chosen for; null when chosen from the book alone.
	 */
	private String prompt;

	/**
	 * Audio of the character introducing themselves in this voice; changes with the voice.
	 */
	private String sampleUrl;
}
