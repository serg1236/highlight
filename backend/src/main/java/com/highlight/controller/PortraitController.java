package com.highlight.controller;

import com.highlight.dto.PortraitDto;
import com.highlight.dto.PortraitEditRequest;
import com.highlight.service.PortraitService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.List;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class PortraitController {

	/**
	 * A portrait's image never changes; an edit is a new portrait with its own id.
	 */
	private static final CacheControl IMAGE_CACHE = CacheControl.maxAge(Duration.ofDays(365)).cachePublic()
			.immutable();

	private final PortraitService portraitService;

	@GetMapping("/characters/{characterId}/portraits")
	public List<PortraitDto> getPortraits(@PathVariable Long characterId) {
		return portraitService.getPortraits(characterId);
	}

	/**
	 * Returns the portrait showing the character at {@code offset} (the base when omitted): 200 when it exists,
	 * 202 when it is being generated (poll {@code GET /api/characters/{id}/portraits}).
	 */
	@PostMapping("/characters/{characterId}/portraits")
	public ResponseEntity<PortraitDto> requestPortrait(@PathVariable Long characterId,
													   @RequestParam(required = false) @Min(0) Integer offset) {
		var result = portraitService.requestPortrait(characterId, offset);
		return ResponseEntity.status(result.queued() ? HttpStatus.ACCEPTED : HttpStatus.OK).body(result.portrait());
	}

	@PostMapping("/portraits/{portraitId}/edits")
	public ResponseEntity<PortraitDto> edit(@PathVariable Long portraitId,
											@Valid @RequestBody PortraitEditRequest request) {
		return ResponseEntity.status(HttpStatus.ACCEPTED).body(portraitService.edit(portraitId, request.getPrompt()));
	}

	@GetMapping("/portraits/{portraitId}/image")
	public ResponseEntity<byte[]> getImage(@PathVariable Long portraitId) {
		var image = portraitService.getImage(portraitId);
		return ResponseEntity.ok()
				.contentType(MediaType.parseMediaType(image.mimeType()))
				.cacheControl(IMAGE_CACHE)
				.body(image.bytes());
	}
}
