package com.highlight.service.support;

/**
 * Stores portrait and comic image files, grouped per book.
 */
public interface ImageStorage {

	/**
	 * Writes the image atomically and returns its file name, {@code char_<characterId>_<version>_<offset>.<ext>}.
	 */
	String store(Long bookId, Long characterId, int version, int storyOffset, byte[] bytes, String mimeType);

	/**
	 * Writes the image atomically and returns its file name, {@code <baseName>.<ext>}.
	 *
	 * @param baseName a portrait name ({@code char_<characterId>_<version>_<offset>}), a comic background
	 *                 ({@code comic_<comicId>_bg}) or a panel image ({@code comic_<comicId>_p<index>_v<version>})
	 * @throws IllegalArgumentException for any other name or an unsupported image type
	 */
	String store(Long bookId, String baseName, byte[] bytes, String mimeType);

	byte[] read(Long bookId, String fileName);

	void delete(Long bookId, String fileName);

	/**
	 * Removes every image of the comic; does nothing when there is none.
	 */
	void deleteComic(Long bookId, Long comicId);

	/**
	 * Removes the book's folder with all its images; does nothing when it does not exist.
	 */
	void deleteBook(Long bookId);
}
