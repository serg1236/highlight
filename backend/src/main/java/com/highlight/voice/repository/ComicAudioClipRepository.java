package com.highlight.voice.repository;

import com.highlight.voice.entity.AudioClipStatus;
import com.highlight.voice.entity.ComicAudioClip;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface ComicAudioClipRepository extends JpaRepository<ComicAudioClip, Long> {

	List<ComicAudioClip> findAllByComicId(Long comicId);

	List<ComicAudioClip> findAllByStatusIn(Collection<AudioClipStatus> statuses);
}
