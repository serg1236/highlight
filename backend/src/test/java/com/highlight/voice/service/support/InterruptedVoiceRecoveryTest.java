package com.highlight.voice.service.support;

import com.highlight.voice.entity.AudioClipStatus;
import com.highlight.voice.entity.ComicAudioClip;
import com.highlight.voice.repository.ComicAudioClipRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InterruptedVoiceRecoveryTest {

	@Mock
	private ComicAudioClipRepository clipRepository;

	@InjectMocks
	private InterruptedVoiceRecovery recovery;

	@Test
	void recoverInterruptedClips_marksQueuedAndGeneratingClipsFailed() {
		// given
		var pending = ComicAudioClip.builder().id(1L).comicId(100L).status(AudioClipStatus.PENDING).build();
		var generating = ComicAudioClip.builder().id(2L).comicId(100L).status(AudioClipStatus.GENERATING).build();
		var clips = List.of(pending, generating);
		when(clipRepository.findAllByStatusIn(List.of(AudioClipStatus.PENDING, AudioClipStatus.GENERATING)))
				.thenReturn(clips);

		// when
		recovery.recoverInterruptedClips();

		// then
		for (var clip : clips) {
			assertEquals(AudioClipStatus.FAILED, clip.getStatus());
			assertEquals(InterruptedVoiceRecovery.INTERRUPTED_MESSAGE, clip.getErrorMessage());
		}
		verify(clipRepository).saveAll(clips);
	}
}
