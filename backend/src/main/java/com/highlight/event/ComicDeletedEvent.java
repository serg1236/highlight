package com.highlight.event;

/**
 * Published inside the delete transaction; the comic's image files are removed after it commits.
 */
public record ComicDeletedEvent(Long bookId, Long comicId) {
}
