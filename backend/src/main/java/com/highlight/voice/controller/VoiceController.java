package com.highlight.voice.controller;

import com.highlight.voice.dto.NarrationDto;
import com.highlight.voice.service.NarrationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class VoiceController {

	/**
	 * A clip's audio URL carries the hash of what it says, so a regenerated clip gets a new URL.
	 */
	private static final CacheControl AUDIO_CACHE = CacheControl.maxAge(Duration.ofDays(365)).cachePublic()
			.immutable();

	private final NarrationService narrationService;

	/**
	 * The comic's narration segments and their clips; never starts any generation.
	 */
	@GetMapping("/comics/{comicId}/narration")
	public NarrationDto getNarration(@PathVariable Long comicId) {
		return narrationService.get(comicId);
	}

	/**
	 * Generates the clips that are missing, out of date or failed; poll {@code GET /api/comics/{id}/narration} until
	 * its status is no longer GENERATING.
	 */
	@PostMapping("/comics/{comicId}/narration")
	public ResponseEntity<NarrationDto> prepareNarration(@PathVariable Long comicId) {
		return ResponseEntity.status(HttpStatus.ACCEPTED).body(narrationService.prepare(comicId));
	}

	@GetMapping("/audio-clips/{clipId}")
	public ResponseEntity<byte[]> getAudioClip(@PathVariable Long clipId) {
		var audio = narrationService.getClipAudio(clipId);
		return ResponseEntity.ok()
				.contentType(MediaType.parseMediaType(audio.mimeType()))
				.cacheControl(AUDIO_CACHE)
				.body(audio.bytes());
	}
}
