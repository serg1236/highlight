package com.highlight.service.support;

import com.highlight.event.ComicDeletedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Removes a deleted comic's image files once the delete has committed, so a rolled-back delete keeps its images.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ComicImageCleaner {

	private final ImageStorage imageStorage;

	@TransactionalEventListener
	public void onComicDeleted(ComicDeletedEvent event) {
		try {
			imageStorage.deleteComic(event.bookId(), event.comicId());
		} catch (RuntimeException e) {
			log.error("Could not delete images of deleted comic: bookId={}, comicId={}", event.bookId(),
					event.comicId(), e);
		}
	}
}
