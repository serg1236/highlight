package com.highlight.service.support;

/**
 * Stores portrait image files, grouped per book.
 */
public interface ImageStorage {

	/**
	 * Writes the image atomically and returns its file name, {@code char_<characterId>_<version>_<offset>.<ext>}.
	 */
	String store(Long bookId, Long characterId, int version, int storyOffset, byte[] bytes, String mimeType);

	byte[] read(Long bookId, String fileName);

	void delete(Long bookId, String fileName);

	/**
	 * Removes the book's folder with all its images; does nothing when it does not exist.
	 */
	void deleteBook(Long bookId);
}
