package com.highlight.service.support;

import com.highlight.event.BookDeletedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Removes a deleted book's image folder once the delete has committed, so a rolled-back delete keeps its images.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BookImageCleaner {

	private final ImageStorage imageStorage;

	@TransactionalEventListener
	public void onBookDeleted(BookDeletedEvent event) {
		try {
			imageStorage.deleteBook(event.bookId());
		} catch (RuntimeException e) {
			log.error("Could not delete images of deleted book: bookId={}", event.bookId(), e);
		}
	}
}
