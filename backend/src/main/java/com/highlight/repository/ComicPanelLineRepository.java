package com.highlight.repository;

import com.highlight.entity.ComicPanelLine;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface ComicPanelLineRepository extends JpaRepository<ComicPanelLine, Long> {

	List<ComicPanelLine> findAllByPanelIdInOrderByPanelIdAscLineIndexAsc(Collection<Long> panelIds);
}
