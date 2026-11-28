package com.highlight.repository;

import com.highlight.entity.ComicPanel;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ComicPanelRepository extends JpaRepository<ComicPanel, Long> {

	List<ComicPanel> findAllByComicIdOrderByPanelIndex(Long comicId);
}
