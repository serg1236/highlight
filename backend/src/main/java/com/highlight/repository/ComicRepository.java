package com.highlight.repository;

import com.highlight.entity.Comic;
import com.highlight.entity.ComicStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;

public interface ComicRepository extends JpaRepository<Comic, Long> {

	List<Comic> findAllByBookIdOrderByCreatedAtDesc(Long bookId);

	List<Comic> findAllByStatusIn(Collection<ComicStatus> statuses);

	/**
	 * Adds the usage of one call atomically; the panels of a comic are drawn at once.
	 */
	@Transactional
	@Modifying
	@Query("""
			update Comic c set c.inputTokens = c.inputTokens + :inputTokens,
			c.outputTokens = c.outputTokens + :outputTokens, c.costUsd = c.costUsd + :costUsd,
			c.imageCostUsd = c.imageCostUsd + :imageCostUsd
			where c.id = :comicId""")
	int addUsage(Long comicId, long inputTokens, long outputTokens, BigDecimal costUsd, BigDecimal imageCostUsd);
}
