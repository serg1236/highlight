package com.highlight.voice.service;

import com.highlight.voice.dto.AudioClipContent;
import com.highlight.voice.dto.NarrationDto;

/**
 * Audio narration of comics: one clip per spoken segment (a panel's narration, a dialog line), generated only when the
 * reader asks for it.
 */
public interface NarrationService {

	/**
	 * The comic's segments and whether each one has a current clip; never starts any generation.
	 *
	 * @throws com.highlight.exception.ResourceNotFoundException when the comic does not exist
	 * @throws com.highlight.exception.ConflictException         when the comic is not READY
	 */
	NarrationDto get(Long comicId);

	/**
	 * Queues a clip for every segment that has none, an out-of-date one or a failed one, and returns the new state;
	 * poll {@link #get(Long)} until the status is no longer GENERATING.
	 *
	 * @throws com.highlight.exception.ResourceNotFoundException when the comic does not exist
	 * @throws com.highlight.exception.ConflictException         when the comic is not READY or speech is not configured
	 */
	NarrationDto prepare(Long comicId);

	/**
	 * @throws com.highlight.exception.ResourceNotFoundException when the clip does not exist or has no audio yet
	 */
	AudioClipContent getClipAudio(Long clipId);
}
