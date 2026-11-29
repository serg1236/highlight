package com.highlight.service;

import com.highlight.dto.BubbleDto;
import com.highlight.dto.CaptionDto;
import com.highlight.dto.ComicCreatedDto;
import com.highlight.dto.ComicDto;
import com.highlight.dto.ComicImage;
import com.highlight.dto.ComicPanelImageDto;
import com.highlight.dto.ComicRequest;

import java.util.List;

/**
 * Comics drawn from one scene of a book. Generation runs in the background: a script, an empty background of the
 * location, then the panels.
 */
public interface ComicService {

	/**
	 * Queues a comic of the requested scene, or of the scene the prompt means.
	 *
	 * @throws com.highlight.exception.ConflictException        when the book is not ready or the scene has no text
	 * @throws com.highlight.exception.NoMatchingSceneException when no scene matches the prompt
	 */
	ComicCreatedDto create(Long bookId, ComicRequest request);

	/**
	 * The book's comics, newest first, without their panels.
	 */
	List<ComicDto> getComics(Long bookId);

	ComicDto getComic(Long comicId);

	void delete(Long comicId);

	/**
	 * Queues the next image version of the panel, optionally with an extra instruction.
	 *
	 * @throws com.highlight.exception.ConflictException when the comic is still being generated
	 */
	ComicPanelImageDto regeneratePanel(Long panelId, String prompt);

	/**
	 * Replaces the reader's bubbles of a panel image: one per dialog line of its panel.
	 *
	 * @throws com.highlight.exception.ResourceNotFoundException when the image is unknown
	 * @throws com.highlight.exception.ConflictException         when the image is not READY
	 * @throws com.highlight.exception.InvalidRequestException   when the image has no bubble area or the bubbles do
	 *                                                           not match the panel's dialog lines one to one
	 */
	ComicPanelImageDto saveBubbles(Long imageId, List<BubbleDto> bubbles);

	/**
	 * Replaces the reader's caption lines of a panel image without a bubble area: one per dialog line of its panel.
	 *
	 * @throws com.highlight.exception.ResourceNotFoundException when the image is unknown
	 * @throws com.highlight.exception.ConflictException         when the image is not READY
	 * @throws com.highlight.exception.InvalidRequestException   when the image has a bubble area or the captions do
	 *                                                           not match the panel's dialog lines one to one
	 */
	ComicPanelImageDto saveCaptions(Long imageId, List<CaptionDto> captions);

	/**
	 * Drops the reader's bubbles or captions of a panel image, so it is lettered as drawn again.
	 *
	 * @throws com.highlight.exception.ResourceNotFoundException when the image is unknown
	 */
	void resetLettering(Long imageId);

	/**
	 * Queues a new comic that copies the comic's script (panels, characters, dialog, continuity sheet) and draws it
	 * again, without a Claude call, so image models and prompts can be compared on the same script.
	 *
	 * @param imageModel one of the configured comic image models; null for the default
	 * @return the new comic, PENDING
	 * @throws com.highlight.exception.ConflictException       when the comic has not finished or has no script
	 * @throws com.highlight.exception.InvalidRequestException when the image model is not configured
	 */
	ComicDto redraw(Long comicId, String imageModel);

	/**
	 * The primary plate of the comic's first location.
	 *
	 * @throws com.highlight.exception.ResourceNotFoundException when the comic is unknown or that plate is not READY
	 */
	ComicImage getBackground(Long comicId);

	/**
	 * @throws com.highlight.exception.ResourceNotFoundException when the plate is unknown or not READY
	 */
	ComicImage getBackgroundImage(Long backgroundId);

	/**
	 * @throws com.highlight.exception.ResourceNotFoundException when the image is unknown or not READY
	 */
	ComicImage getPanelImage(Long imageId);
}
