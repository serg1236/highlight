package com.highlight.repository;

import com.highlight.entity.Book;
import com.highlight.entity.BookStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface BookRepository extends JpaRepository<Book, Long> {

	List<Book> findAllByOrderByCreatedAtDesc();

	List<Book> findAllByStatusIn(Collection<BookStatus> statuses);

	/**
	 * Sets the status in place, so concurrent usage updates of portrait jobs are not overwritten.
	 */
	@Transactional
	@Modifying
	@Query("""
			update Book b set b.status = :status, b.errorMessage = :errorMessage, b.updatedAt = :now
			where b.id = :bookId""")
	int updateStatus(Long bookId, BookStatus status, String errorMessage, Instant now);

	boolean existsByIdAndArchivedAtIsNotNull(Long id);

	/**
	 * Sets the archive time in place, so concurrent usage updates of portrait jobs are not overwritten; null puts the
	 * book back on the shelf.
	 */
	@Transactional
	@Modifying
	@Query("update Book b set b.archivedAt = :archivedAt where b.id = :bookId")
	int updateArchivedAt(Long bookId, Instant archivedAt);

	/**
	 * Adds the usage of one portrait job atomically; several jobs of a book run at once.
	 */
	@Transactional
	@Modifying
	@Query("""
			update Book b set b.inputTokens = b.inputTokens + :inputTokens,
			b.outputTokens = b.outputTokens + :outputTokens, b.costUsd = b.costUsd + :costUsd,
			b.imageCostUsd = b.imageCostUsd + :imageCostUsd
			where b.id = :bookId""")
	int addPortraitUsage(Long bookId, long inputTokens, long outputTokens, BigDecimal costUsd,
						 BigDecimal imageCostUsd);
}
