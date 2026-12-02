package com.highlight.voice.service.support;

import com.highlight.voice.entity.AudioClipStatus;
import com.highlight.voice.repository.ComicAudioClipRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Speech calls run in memory, so a clip still queued or generating at startup was interrupted by a restart. It
 * fails, and voicing the comic again retries it.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InterruptedVoiceRecovery {

	static final String INTERRUPTED_MESSAGE = "Speech generation was interrupted by an application restart";

	private final ComicAudioClipRepository clipRepository;

	@EventListener(ApplicationReadyEvent.class)
	public void recoverInterruptedClips() {
		var clips = clipRepository.findAllByStatusIn(List.of(AudioClipStatus.PENDING, AudioClipStatus.GENERATING));
		for (var clip : clips) {
			clip.setStatus(AudioClipStatus.FAILED);
			clip.setErrorMessage(INTERRUPTED_MESSAGE);
			log.warn("Marked interrupted audio clip as failed: clipId={}, comicId={}", clip.getId(), clip.getComicId());
		}
		clipRepository.saveAll(clips);
	}
}
