package com.highlight.repository;

import com.highlight.entity.ComicPanelImage;
import com.highlight.entity.ImageStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ComicPanelImageRepository extends JpaRepository<ComicPanelImage, Long> {

	List<ComicPanelImage> findAllByComicIdOrderByPanelIdAscVersionAsc(Long comicId);

	/**
	 * The newest version of a panel, whatever its status.
	 */
	Optional<ComicPanelImage> findFirstByPanelIdOrderByVersionDesc(Long panelId);

	Optional<ComicPanelImage> findFirstByPanelIdAndStatusOrderByVersionDesc(Long panelId, ImageStatus status);

	List<ComicPanelImage> findAllByStatusIn(Collection<ImageStatus> statuses);
}
