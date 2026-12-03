package com.highlight.service.support;

import com.highlight.exception.ConflictException;
import com.highlight.repository.BookRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Keeps archived books read-only. Checked where a user's change comes in, not inside jobs, so a job started before
 * the book was archived still finishes.
 */
@Component
@RequiredArgsConstructor
public class ArchivedBookGuard {

	private final BookRepository bookRepository;

	/**
	 * @throws ConflictException if the book is archived; an unknown book passes
	 */
	public void requireNotArchived(Long bookId) {
		if (bookRepository.existsByIdAndArchivedAtIsNotNull(bookId)) {
			throw new ConflictException("Book " + bookId + " is archived; return it to the shelf to change it");
		}
	}
}
