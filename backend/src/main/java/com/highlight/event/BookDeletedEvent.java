package com.highlight.event;

/**
 * Published inside the delete transaction; the book's image files are removed after it commits.
 */
public record BookDeletedEvent(Long bookId) {
}
