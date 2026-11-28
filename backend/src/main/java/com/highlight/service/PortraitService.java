package com.highlight.service;

import com.highlight.dto.PortraitDto;
import com.highlight.dto.PortraitImage;
import com.highlight.dto.PortraitRequestResult;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Reference portraits of characters: a base image per character, looks for later points of the story, and
 * user edits. Images are generated in the background.
 */
public interface PortraitService {

	/**
	 * Generates the base portraits of the book's most significant characters, then sets the book from
	 * {@code GENERATING_CHARACTERS} to {@code READY}. Does nothing for a book in another status. Never throws.
	 */
	void generateInitial(Long bookId);

	/**
	 * All versions of all slots of the character, base first.
	 */
	List<PortraitDto> getPortraits(Long characterId);

	/**
	 * The highest READY version of the slot that shows the character at {@code offset} (the base when null), or a
	 * newly queued one when there is none. A missing base is generated before the look.
	 *
	 * @throws com.highlight.exception.ConflictException when the book is not ready for portraits, or the base is
	 *                                                   still being generated for a look
	 */
	PortraitRequestResult requestPortrait(Long characterId, Integer offset);

	/**
	 * The portrait that shows the character at {@code offset}, once it has been generated. Like
	 * {@link #requestPortrait}, it reuses a READY or running portrait of the slot or queues one; when the look needs
	 * a base that is still being generated, it waits for the base instead of failing. The future completes with the
	 * portrait as stored when its job ends, so its status is READY or FAILED.
	 *
	 * @throws com.highlight.exception.ConflictException when the book is not ready for portraits
	 */
	CompletableFuture<PortraitDto> ensurePortrait(Long characterId, int offset);

	/**
	 * Queues the next version of the portrait's slot, edited from it as the prompt says.
	 *
	 * @throws com.highlight.exception.ConflictException when the portrait is not READY
	 */
	PortraitDto edit(Long portraitId, String prompt);

	/**
	 * @throws com.highlight.exception.ResourceNotFoundException when the portrait is unknown or not READY
	 */
	PortraitImage getImage(Long portraitId);
}
