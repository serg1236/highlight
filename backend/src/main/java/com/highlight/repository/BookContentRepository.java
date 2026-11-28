package com.highlight.repository;

import com.highlight.entity.BookContent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface BookContentRepository extends JpaRepository<BookContent, Long> {

	/**
	 * {@code length} characters of the book text from offset {@code start} (0-based), without loading the whole
	 * text; shorter at the end of the book.
	 */
	@Query(value = "select substring(text from :start + 1 for :length) from book_content where book_id = :bookId",
			nativeQuery = true)
	String findExcerpt(Long bookId, int start, int length);
}
