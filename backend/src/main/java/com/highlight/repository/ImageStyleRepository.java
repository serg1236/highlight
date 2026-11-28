package com.highlight.repository;

import com.highlight.entity.ImageStyle;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ImageStyleRepository extends JpaRepository<ImageStyle, Long> {

	Optional<ImageStyle> findFirstByOrderByIdAsc();
}
