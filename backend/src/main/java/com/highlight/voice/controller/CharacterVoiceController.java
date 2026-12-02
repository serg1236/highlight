package com.highlight.voice.controller;

import com.highlight.voice.dto.CharacterVoiceDto;
import com.highlight.voice.dto.CharacterVoiceRequest;
import com.highlight.voice.service.CharacterVoiceService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;

@RestController
@RequestMapping("/api/characters/{characterId}/voice")
@RequiredArgsConstructor
public class CharacterVoiceController {

	/**
	 * The sample URL carries the voice id, so a new voice gets a new URL.
	 */
	private static final CacheControl SAMPLE_CACHE = CacheControl.maxAge(Duration.ofDays(365)).cachePublic()
			.immutable();

	private final CharacterVoiceService characterVoiceService;

	/**
	 * Has Claude choose a voice from the ElevenLabs voice library, a different one when the character has a voice;
	 * answers once the voice is chosen, which takes up to a minute.
	 */
	@PostMapping
	public CharacterVoiceDto choose(@PathVariable Long characterId,
									@Valid @RequestBody(required = false) CharacterVoiceRequest request) {
		return characterVoiceService.choose(characterId, request == null ? null : request.getPrompt());
	}

	@DeleteMapping
	public ResponseEntity<Void> delete(@PathVariable Long characterId) {
		characterVoiceService.delete(characterId);
		return ResponseEntity.noContent().build();
	}

	/**
	 * The character introducing themselves in their voice; the first request synthesizes it.
	 */
	@GetMapping("/sample")
	public ResponseEntity<byte[]> getSample(@PathVariable Long characterId) {
		var audio = characterVoiceService.sample(characterId);
		return ResponseEntity.ok()
				.contentType(MediaType.parseMediaType(audio.mimeType()))
				.cacheControl(SAMPLE_CACHE)
				.body(audio.bytes());
	}
}
