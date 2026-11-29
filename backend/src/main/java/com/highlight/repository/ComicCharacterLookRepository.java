package com.highlight.repository;

import com.highlight.entity.ComicCharacterLook;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ComicCharacterLookRepository extends JpaRepository<ComicCharacterLook, Long> {

	List<ComicCharacterLook> findAllByComicId(Long comicId);
}
