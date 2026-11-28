package com.highlight.service;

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
	 * @throws com.highlight.exception.ResourceNotFoundException when the comic is unknown or its background is not
	 *                                                           READY
	 */
	ComicImage getBackground(Long comicId);

	/**
	 * @throws com.highlight.exception.ResourceNotFoundException when the image is unknown or not READY
	 */
	ComicImage getPanelImage(Long imageId);
}
