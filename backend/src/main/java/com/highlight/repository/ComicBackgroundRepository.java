package com.highlight.repository;

import com.highlight.entity.ComicBackground;
import com.highlight.entity.ImageStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface ComicBackgroundRepository extends JpaRepository<ComicBackground, Long> {

	List<ComicBackground> findAllByComicIdInOrderByIdAsc(Collection<Long> comicIds);

	List<ComicBackground> findAllByStatusIn(Collection<ImageStatus> statuses);
}
