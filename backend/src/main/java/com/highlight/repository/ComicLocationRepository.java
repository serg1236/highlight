package com.highlight.repository;

import com.highlight.entity.ComicLocation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ComicLocationRepository extends JpaRepository<ComicLocation, Long> {

	List<ComicLocation> findAllByComicIdOrderByLocationIndex(Long comicId);
}
