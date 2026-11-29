package com.highlight.controller;

import com.highlight.dto.*;
import com.highlight.service.ComicService;
import jakarta.validation.Valid;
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
public class ComicController {

	/**
	 * A panel image never changes, because regenerating a panel adds a new image with its own id; a comic's
	 * background plates are drawn once.
	 */
	private static final CacheControl IMAGE_CACHE = CacheControl.maxAge(Duration.ofDays(365)).cachePublic()
			.immutable();

	private final ComicService comicService;

	/**
	 * Queues a comic; poll {@code GET /api/comics/{id}} until it is READY or FAILED.
	 */
	@PostMapping("/books/{bookId}/comics")
	public ResponseEntity<ComicCreatedDto> create(@PathVariable Long bookId, @Valid @RequestBody ComicRequest request) {
		return ResponseEntity.status(HttpStatus.ACCEPTED).body(comicService.create(bookId, request));
	}

	@GetMapping("/books/{bookId}/comics")
	public List<ComicDto> getComics(@PathVariable Long bookId) {
		return comicService.getComics(bookId);
	}

	@GetMapping("/comics/{comicId}")
	public ComicDto getComic(@PathVariable Long comicId) {
		return comicService.getComic(comicId);
	}

	@DeleteMapping("/comics/{comicId}")
	public ResponseEntity<Void> delete(@PathVariable Long comicId) {
		comicService.delete(comicId);
		return ResponseEntity.noContent().build();
	}

	/**
	 * Queues a new comic drawn again from this comic's script, optionally with another image model; poll the
	 * returned comic until it is READY or FAILED.
	 */
	@PostMapping("/comics/{comicId}/redraw")
	public ResponseEntity<ComicDto> redraw(@PathVariable Long comicId,
										   @Valid @RequestBody(required = false) ComicRedrawRequest request) {
		var imageModel = request == null ? null : request.getImageModel();
		return ResponseEntity.status(HttpStatus.ACCEPTED).body(comicService.redraw(comicId, imageModel));
	}

	@PostMapping("/panels/{panelId}/images")
	public ResponseEntity<ComicPanelImageDto> regeneratePanel(@PathVariable Long panelId,
															  @Valid @RequestBody(required = false) PanelImageRequest request) {
		var prompt = request == null ? null : request.getPrompt();
		return ResponseEntity.status(HttpStatus.ACCEPTED).body(comicService.regeneratePanel(panelId, prompt));
	}

	/**
	 * Saves the reader's bubbles of a panel image; send every bubble each time, on pointer release or text blur.
	 */
	@PutMapping("/panel-images/{imageId}/bubbles")
	public ComicPanelImageDto saveBubbles(@PathVariable Long imageId, @Valid @RequestBody BubblesRequest request) {
		return comicService.saveBubbles(imageId, request.getBubbles());
	}

	/**
	 * Saves the reader's caption lines of a panel image without a bubble area; send every line each time.
	 */
	@PutMapping("/panel-images/{imageId}/captions")
	public ComicPanelImageDto saveCaptions(@PathVariable Long imageId, @Valid @RequestBody CaptionsRequest request) {
		return comicService.saveCaptions(imageId, request.getCaptions());
	}

	@DeleteMapping("/panel-images/{imageId}/lettering")
	public ResponseEntity<Void> resetLettering(@PathVariable Long imageId) {
		comicService.resetLettering(imageId);
		return ResponseEntity.noContent().build();
	}

	@GetMapping("/comics/{comicId}/background")
	public ResponseEntity<byte[]> getBackground(@PathVariable Long comicId) {
		var image = comicService.getBackground(comicId);
		return ResponseEntity.ok()
				.contentType(MediaType.parseMediaType(image.mimeType()))
				.cacheControl(IMAGE_CACHE)
				.body(image.bytes());
	}

	@GetMapping("/comic-backgrounds/{backgroundId}")
	public ResponseEntity<byte[]> getBackgroundImage(@PathVariable Long backgroundId) {
		var image = comicService.getBackgroundImage(backgroundId);
		return ResponseEntity.ok()
				.contentType(MediaType.parseMediaType(image.mimeType()))
				.cacheControl(IMAGE_CACHE)
				.body(image.bytes());
	}

	@GetMapping("/panel-images/{imageId}")
	public ResponseEntity<byte[]> getPanelImage(@PathVariable Long imageId) {
		var image = comicService.getPanelImage(imageId);
		return ResponseEntity.ok()
				.contentType(MediaType.parseMediaType(image.mimeType()))
				.cacheControl(IMAGE_CACHE)
				.body(image.bytes());
	}
}
