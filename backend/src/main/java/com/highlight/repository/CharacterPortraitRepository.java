package com.highlight.repository;

import com.highlight.entity.CharacterPortrait;
import com.highlight.entity.PortraitStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface CharacterPortraitRepository extends JpaRepository<CharacterPortrait, Long> {

	List<CharacterPortrait> findAllByCharacterIdOrderByStoryOffsetAscVersionAsc(Long characterId);

	List<CharacterPortrait> findAllByBookIdAndStoryOffsetAndStatus(Long bookId, int storyOffset,
																   PortraitStatus status);

	/**
	 * The newest version of a slot, whatever its status.
	 */
	Optional<CharacterPortrait> findFirstByCharacterIdAndStoryOffsetOrderByVersionDesc(Long characterId,
																					   int storyOffset);

	Optional<CharacterPortrait> findFirstByCharacterIdAndStoryOffsetAndStatusOrderByVersionDesc(Long characterId,
																								int storyOffset, PortraitStatus status);

	List<CharacterPortrait> findAllByStatusIn(Collection<PortraitStatus> statuses);
}
