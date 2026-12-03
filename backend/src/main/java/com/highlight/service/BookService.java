package com.highlight.service;

import com.highlight.dto.BookDto;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

public interface BookService {

	/**
	 * Parses and stores the book, then starts extraction (characters, scenes, setting) in the background.
	 */
	BookDto upload(MultipartFile file);

	List<BookDto> listBooks();

	BookDto getBook(Long bookId);

	void deleteBook(Long bookId);

	/**
	 * Puts a finished book into the archive, where it is read-only until it is restored; an archived book stays as it is.
	 */
	BookDto archive(Long bookId);

	/**
	 * Returns the book from the archive to the shelf; a book on the shelf stays as it is.
	 */
	BookDto restore(Long bookId);
}
