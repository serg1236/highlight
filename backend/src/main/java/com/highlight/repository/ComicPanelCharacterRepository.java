package com.highlight.repository;

import com.highlight.entity.ComicPanelCharacter;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface ComicPanelCharacterRepository extends JpaRepository<ComicPanelCharacter, Long> {

	List<ComicPanelCharacter> findAllByPanelIdInOrderByPanelIdAscLabelAsc(Collection<Long> panelIds);
}
