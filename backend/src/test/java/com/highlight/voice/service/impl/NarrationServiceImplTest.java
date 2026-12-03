package com.highlight.voice.service.impl;

import com.highlight.entity.Comic;
import com.highlight.entity.ComicPanel;
import com.highlight.entity.ComicPanelImage;
import com.highlight.entity.ComicPanelLine;
import com.highlight.entity.ComicStatus;
import com.highlight.entity.ImageStatus;
import com.highlight.entity.LetteringItem;
import com.highlight.exception.ConflictException;
import com.highlight.exception.ResourceNotFoundException;
import com.highlight.repository.ComicPanelImageRepository;
import com.highlight.repository.ComicPanelLineRepository;
import com.highlight.repository.ComicPanelRepository;
import com.highlight.repository.ComicRepository;
import com.highlight.service.support.ArchivedBookGuard;
import com.highlight.service.support.ImageStorage;
import com.highlight.voice.ai.SpeechSynthesisClient;
import com.highlight.voice.ai.SpeechSynthesisException;
import com.highlight.voice.ai.SynthesizedSpeech;
import com.highlight.voice.config.VoiceProperties;
import com.highlight.voice.config.VoiceProperties.Voice;
import com.highlight.voice.dto.AudioClipContent;
import com.highlight.voice.dto.NarrationDto;
import com.highlight.voice.dto.NarrationSegmentDto;
import com.highlight.voice.dto.NarrationStatus;
import com.highlight.voice.dto.SegmentKind;
import com.highlight.voice.dto.SegmentStatus;
import com.highlight.voice.entity.AudioClipStatus;
import com.highlight.voice.entity.ComicAudioClip;
import com.highlight.voice.repository.ComicAudioClipRepository;
import com.highlight.voice.service.support.AiVoiceCaster;
import com.highlight.voice.service.support.CastingRequest;
import com.highlight.voice.service.support.NarrationSegments;
import com.highlight.voice.service.support.VoiceCaster;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executor;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NarrationServiceImplTest {

	private static final Long COMIC_ID = 100L;

	private static final Long BOOK_ID = 1L;

	private static final String MODEL = "eleven_v4";

	private static final String NARRATOR = "narr";

	private static final String DARCY_VOICE = "m1";

	private static final String FOOTMAN_VOICE = "n1";

	private static final byte[] AUDIO = "mp3".getBytes(StandardCharsets.UTF_8);

	/**
	 * USD per 1000 characters; a 10-character line costs 0.002.
	 */
	private static final BigDecimal PRICE = new BigDecimal("0.20");

	@Mock
	private ComicRepository comicRepository;

	@Mock
	private ComicPanelRepository panelRepository;

	@Mock
	private ComicPanelLineRepository lineRepository;

	@Mock
	private ComicPanelImageRepository panelImageRepository;

	@Mock
	private ComicAudioClipRepository clipRepository;

	@Mock
	private VoiceCaster voiceCaster;

	@Mock
	private SpeechSynthesisClient speechClient;

	@Mock
	private ImageStorage storage;

	@Mock
	private AiVoiceCaster aiVoiceCaster;

	@Mock
	private ArchivedBookGuard archivedBookGuard;

	private final Map<Long, ComicAudioClip> clips = new LinkedHashMap<>();

	private final List<Runnable> queuedJobs = new ArrayList<>();

	private final List<Runnable> castingJobs = new ArrayList<>();

	private final List<ComicPanelImage> images = new ArrayList<>();

	@Test
	void get_neverVoiced_noneWithEverySegmentMissing() {
		// given
		var service = service(queuedJobs::add, "key");
		givenComic(ComicStatus.READY);
		givenScript();
		givenClips();
		when(voiceCaster.currentVoices(List.of(5L))).thenReturn(Map.of());

		// when
		var actual = service.get(COMIC_ID);

		// then
		assertEquals(NarrationDto.builder().comicId(COMIC_ID).status(NarrationStatus.NONE).costUsd(BigDecimal.ZERO)
				.segments(List.of(
						segment(null, 200L, 0, null, SegmentKind.NARRATION, "Narrator", SegmentStatus.MISSING),
						segment(null, 200L, 0, 0, SegmentKind.DIALOG, "Darcy", SegmentStatus.MISSING),
						segment(null, 201L, 1, 0, SegmentKind.DIALOG, "Footman", SegmentStatus.MISSING)))
				.build(), actual);
		verify(voiceCaster, never()).castVoices(anyLong(), any());
	}

	@Test
	void prepare_neverVoiced_queuesEveryClipAndGeneratesThem() {
		// given
		var service = service(queuedJobs::add, "key");
		givenComic(ComicStatus.READY);
		givenScript();
		givenClips();
		givenSavedClips();
		when(voiceCaster.castVoices(BOOK_ID, List.of(5L))).thenReturn(Map.of(5L, DARCY_VOICE));
		givenSpeech(NARRATOR, "He looked at her.", null, 1500);
		givenSpeech(DARCY_VOICE, "Tolerable.", "coldly", 900);
		givenSpeech(FOOTMAN_VOICE, "Sir!", null, 400);

		// when
		var queued = service.prepare(COMIC_ID);
		queuedJobs.forEach(Runnable::run);

		// then
		assertEquals(NarrationStatus.GENERATING, queued.getStatus());
		assertEquals(List.of(SegmentStatus.PENDING, SegmentStatus.PENDING, SegmentStatus.PENDING),
				queued.getSegments().stream().map(NarrationSegmentDto::getStatus).toList());
		when(voiceCaster.currentVoices(List.of(5L))).thenReturn(Map.of(5L, DARCY_VOICE));
		var narration = hash(NARRATOR, null, "He looked at her.");
		var darcy = hash(DARCY_VOICE, "coldly", "Tolerable.");
		var footman = hash(FOOTMAN_VOICE, null, "Sir!");
		assertEquals(NarrationDto.builder().comicId(COMIC_ID).status(NarrationStatus.READY)
				.costUsd(new BigDecimal("0.006200"))
				.segments(List.of(
						ready(1L, 200L, 0, null, SegmentKind.NARRATION, "Narrator", narration, 1500),
						ready(2L, 200L, 0, 0, SegmentKind.DIALOG, "Darcy", darcy, 900),
						ready(3L, 201L, 1, 0, SegmentKind.DIALOG, "Footman", footman, 400)))
				.build(), service.get(COMIC_ID));
		var clip = clips.get(2L);
		assertEquals(List.of(COMIC_ID, BOOK_ID, 200L, 0, DARCY_VOICE, MODEL, darcy, AudioClipStatus.READY,
						"comic_100_p0_l0.mp3", "audio/mpeg", 900, 10, new BigDecimal("0.002000")),
				List.of(clip.getComicId(), clip.getBookId(), clip.getPanelId(), clip.getLineIndex(), clip.getVoiceId(),
						clip.getModel(), clip.getTextHash(), clip.getStatus(), clip.getFileName(), clip.getMimeType(),
						clip.getDurationMs(), clip.getCharacters(), clip.getCostUsd()));
		assertNull(clip.getErrorMessage());
	}

	@Test
	void prepare_letteringEdited_regeneratesOnlyThatLine() {
		// given
		var service = service(Runnable::run, "key");
		givenComic(ComicStatus.READY);
		givenScript();
		images.add(ComicPanelImage.builder().id(510L).panelId(200L).version(1).status(ImageStatus.READY)
				.lettering(List.of(LetteringItem.caption(0, "Quite tolerable."))).build());
		images.add(ComicPanelImage.builder().id(511L).panelId(200L).version(2).status(ImageStatus.FAILED)
				.lettering(List.of(LetteringItem.caption(0, "Ignored: not the image shown."))).build());
		givenClips(readyClip(1L, 200L, null, hash(NARRATOR, null, "He looked at her.")),
				readyClip(2L, 200L, 0, hash(DARCY_VOICE, "coldly", "Tolerable.")),
				readyClip(3L, 201L, 0, hash(FOOTMAN_VOICE, null, "Sir!")));
		when(voiceCaster.currentVoices(List.of(5L))).thenReturn(Map.of(5L, DARCY_VOICE));
		assertEquals(List.of(SegmentStatus.READY, SegmentStatus.STALE, SegmentStatus.READY),
				service.get(COMIC_ID).getSegments().stream().map(NarrationSegmentDto::getStatus).toList());
		assertEquals(NarrationStatus.OUTDATED, service.get(COMIC_ID).getStatus());
		givenSavedClips();
		when(voiceCaster.castVoices(BOOK_ID, List.of(5L))).thenReturn(Map.of(5L, DARCY_VOICE));
		givenSpeech(DARCY_VOICE, "Quite tolerable.", "coldly", 1200);

		// when
		var actual = service.prepare(COMIC_ID);

		// then
		assertEquals(NarrationStatus.READY, actual.getStatus());
		assertEquals(hash(DARCY_VOICE, "coldly", "Quite tolerable."), clips.get(2L).getTextHash());
		verify(speechClient, never()).synthesize(NARRATOR, "He looked at her.", null);
		verify(speechClient, never()).synthesize(FOOTMAN_VOICE, "Sir!", null);
	}

	@Test
	void prepare_lineRemoved_deletesItsClip() {
		// given
		var service = service(Runnable::run, "key");
		givenComic(ComicStatus.READY);
		givenScript();
		var orphan = readyClip(4L, 201L, 1, "old");
		givenClips(readyClip(1L, 200L, null, hash(NARRATOR, null, "He looked at her.")),
				readyClip(2L, 200L, 0, hash(DARCY_VOICE, "coldly", "Tolerable.")),
				readyClip(3L, 201L, 0, hash(FOOTMAN_VOICE, null, "Sir!")), orphan);
		when(voiceCaster.castVoices(BOOK_ID, List.of(5L))).thenReturn(Map.of(5L, DARCY_VOICE));
		when(voiceCaster.currentVoices(List.of(5L))).thenReturn(Map.of(5L, DARCY_VOICE));
		doAnswer(invocation -> clips.remove(4L)).when(clipRepository).delete(orphan);

		// when
		var actual = service.prepare(COMIC_ID);

		// then
		assertEquals(NarrationStatus.READY, actual.getStatus());
		verify(storage).delete(BOOK_ID, "comic_100_p1_l1.mp3");
		verify(speechClient, never()).synthesize(anyString(), anyString(), any());
	}

	@Test
	void prepare_speechFails_marksClipFailed() {
		// given
		var service = service(Runnable::run, "key");
		givenComic(ComicStatus.READY);
		givenScript();
		givenClips(readyClip(1L, 200L, null, hash(NARRATOR, null, "He looked at her.")),
				readyClip(3L, 201L, 0, hash(FOOTMAN_VOICE, null, "Sir!")));
		givenSavedClips();
		when(voiceCaster.castVoices(BOOK_ID, List.of(5L))).thenReturn(Map.of(5L, DARCY_VOICE));
		when(voiceCaster.currentVoices(List.of(5L))).thenReturn(Map.of(5L, DARCY_VOICE));
		when(speechClient.synthesize(DARCY_VOICE, "Tolerable.", "coldly"))
				.thenThrow(new SpeechSynthesisException("ElevenLabs returned 429: busy"));

		// when
		var actual = service.prepare(COMIC_ID);

		// then
		assertEquals(NarrationStatus.FAILED, actual.getStatus());
		var failed = clips.get(4L);
		assertEquals(List.of(AudioClipStatus.FAILED, "SpeechSynthesisException: ElevenLabs returned 429: busy"),
				List.of(failed.getStatus(), failed.getErrorMessage()));
		verify(storage, never()).store(anyLong(), anyString(), any(), anyString());
	}

	@Test
	void prepare_notConfigured_shouldThrowException() {
		// given
		var service = service(Runnable::run, null);

		// when
		var exception = assertThrows(ConflictException.class, () -> service.prepare(COMIC_ID));

		// then
		assertEquals(NarrationServiceImpl.NOT_CONFIGURED, exception.getMessage());
	}

	@Test
	void prepare_comicStillDrawing_shouldThrowException() {
		// given
		var service = service(Runnable::run, "key");
		givenComic(ComicStatus.DRAWING_PANELS);

		// when / then
		assertThrows(ConflictException.class, () -> service.prepare(COMIC_ID));
	}

	@Test
	void prepare_archivedBook_shouldThrowException() {
		// given
		var service = service(queuedJobs::add, "key");
		givenComic(ComicStatus.READY);
		doThrow(new ConflictException("Book 1 is archived")).when(archivedBookGuard).requireNotArchived(BOOK_ID);

		// when / then
		assertThrows(ConflictException.class, () -> service.prepare(COMIC_ID));
		assertTrue(queuedJobs.isEmpty());
	}

	@Test
	void get_unknownComic_shouldThrowException() {
		// given
		var service = service(Runnable::run, "key");
		when(comicRepository.findById(COMIC_ID)).thenReturn(Optional.empty());

		// when / then
		assertThrows(ResourceNotFoundException.class, () -> service.get(COMIC_ID));
	}

	@Test
	void getClipAudio_readyClip_returnsBytes() {
		// given
		var service = service(Runnable::run, "key");
		var clip = readyClip(1L, 200L, null, "hash");
		when(clipRepository.findById(1L)).thenReturn(Optional.of(clip));
		when(storage.read(BOOK_ID, "comic_100_p0_n.mp3")).thenReturn(AUDIO);

		// when
		var actual = service.getClipAudio(1L);

		// then
		assertArrayEquals(AUDIO, actual.bytes());
		assertEquals(new AudioClipContent(actual.bytes(), "audio/mpeg"), actual);
	}

	@Test
	void prepare_uncastSpeaker_castingWithoutQueueingClips() {
		// given
		var service = service(queuedJobs::add, "key", true);
		givenComic(ComicStatus.READY);
		givenScript();
		givenClips();
		when(voiceCaster.currentVoices(List.of(5L))).thenReturn(Map.of());
		var expected = NarrationDto.builder().comicId(COMIC_ID).status(NarrationStatus.CASTING)
				.costUsd(BigDecimal.ZERO)
				.segments(List.of(
						segment(null, 200L, 0, null, SegmentKind.NARRATION, "Narrator", SegmentStatus.MISSING),
						segment(null, 200L, 0, 0, SegmentKind.DIALOG, "Darcy", SegmentStatus.MISSING),
						segment(null, 201L, 1, 0, SegmentKind.DIALOG, "Footman", SegmentStatus.MISSING)))
				.build();

		// when
		var actual = service.prepare(COMIC_ID);

		// then
		assertEquals(expected, actual);
	}

	@Test
	void prepare_uncastSpeaker_castsWithClaudeFromTheirLines() {
		// given
		var service = service(queuedJobs::add, "key", true);
		givenComic(ComicStatus.READY);
		givenScript();
		givenClips();
		givenClipSaves();
		when(voiceCaster.currentVoices(List.of(5L))).thenReturn(Map.of());
		when(voiceCaster.castVoices(BOOK_ID, List.of(5L))).thenReturn(Map.of(5L, DARCY_VOICE));
		service.prepare(COMIC_ID);

		// when
		castingJobs.forEach(Runnable::run);

		// then
		verify(aiVoiceCaster).cast(BOOK_ID, List.of(new CastingRequest(5L, null, List.of("Tolerable."), false)));
	}

	@Test
	void prepare_afterCasting_queuesClips() {
		// given
		var service = service(queuedJobs::add, "key", true);
		givenComic(ComicStatus.READY);
		givenScript();
		givenClips();
		givenClipSaves();
		when(voiceCaster.currentVoices(List.of(5L))).thenReturn(Map.of());
		when(voiceCaster.castVoices(BOOK_ID, List.of(5L))).thenReturn(Map.of(5L, DARCY_VOICE));
		service.prepare(COMIC_ID);
		castingJobs.forEach(Runnable::run);

		// when
		var actual = service.get(COMIC_ID).getStatus();

		// then
		assertEquals(NarrationStatus.GENERATING, actual);
	}

	@Test
	void prepare_castingFails_queuesClipsWithPoolVoices() {
		// given
		var service = service(queuedJobs::add, "key", true);
		givenComic(ComicStatus.READY);
		givenScript();
		givenClips();
		givenClipSaves();
		when(voiceCaster.currentVoices(List.of(5L))).thenReturn(Map.of());
		when(aiVoiceCaster.cast(BOOK_ID, List.of(new CastingRequest(5L, null, List.of("Tolerable."), false))))
				.thenThrow(new IllegalStateException("Claude is down"));
		when(voiceCaster.castVoices(BOOK_ID, List.of(5L))).thenReturn(Map.of(5L, DARCY_VOICE));
		service.prepare(COMIC_ID);
		castingJobs.forEach(Runnable::run);

		// when
		var actual = queuedJobs.size();

		// then
		assertEquals(3, actual);
	}

	@Test
	void getClipAudio_clipNotReady_shouldThrowException() {
		// given
		var service = service(Runnable::run, "key");
		var clip = readyClip(1L, 200L, null, "hash");
		clip.setStatus(AudioClipStatus.GENERATING);
		when(clipRepository.findById(1L)).thenReturn(Optional.of(clip));

		// when / then
		assertThrows(ResourceNotFoundException.class, () -> service.getClipAudio(1L));
	}

	private NarrationServiceImpl service(Executor executor, String apiKey) {
		return service(executor, apiKey, false);
	}

	private NarrationServiceImpl service(Executor executor, String apiKey, boolean casting) {
		var properties = new VoiceProperties(apiKey, "http://localhost", MODEL, "mp3_44100_128",
				Duration.ofSeconds(10), 1, new VoiceProperties.Pricing(PRICE), NARRATOR,
				new VoiceProperties.Voices(List.of(new Voice(DARCY_VOICE, "M1")), List.of(new Voice("f1", "F1")),
						List.of(new Voice(FOOTMAN_VOICE, "N1"))),
				new VoiceProperties.Casting(casting, "claude-sonnet-5-5", "medium", 20, 10, 25), "Hi! My name is %s.");
		return new NarrationServiceImpl(comicRepository, panelRepository, lineRepository, panelImageRepository,
				clipRepository, voiceCaster, speechClient, storage, properties, archivedBookGuard, executor, aiVoiceCaster,
				castingJobs::add);
	}

	private void givenComic(ComicStatus status) {
		when(comicRepository.findById(COMIC_ID)).thenReturn(Optional.of(Comic.builder().id(COMIC_ID).bookId(BOOK_ID)
				.status(status).build()));
	}

	/**
	 * Panel 0 has narration and Darcy's line; panel 1 a line of an unknown footman.
	 */
	private void givenScript() {
		when(panelRepository.findAllByComicIdOrderByPanelIndex(COMIC_ID)).thenReturn(List.of(
				ComicPanel.builder().id(200L).comicId(COMIC_ID).panelIndex(0).narration("He looked at her.").build(),
				ComicPanel.builder().id(201L).comicId(COMIC_ID).panelIndex(1).build()));
		when(lineRepository.findAllByPanelIdInOrderByPanelIdAscLineIndexAsc(List.of(200L, 201L))).thenReturn(List.of(
				ComicPanelLine.builder().panelId(200L).lineIndex(0).speakerCharacterId(5L).speakerName("Darcy")
						.text("Tolerable.").delivery("coldly").build(),
				ComicPanelLine.builder().panelId(201L).lineIndex(0).speakerName("Footman").text("Sir!").build()));
		when(panelImageRepository.findAllByComicIdOrderByPanelIdAscVersionAsc(COMIC_ID)).thenReturn(images);
		when(voiceCaster.narratorVoice()).thenReturn(NARRATOR);
		when(voiceCaster.voiceOfUnknown("Footman")).thenReturn(FOOTMAN_VOICE);
		when(speechClient.model()).thenReturn(MODEL);
	}

	private void givenClips(ComicAudioClip... existing) {
		for (var clip : existing) {
			clips.put(clip.getId(), clip);
		}
		when(clipRepository.findAllByComicId(COMIC_ID)).thenAnswer(invocation -> List.copyOf(clips.values()));
	}

	/**
	 * Saving keeps the clip in {@link #clips}, giving a new clip the next free id; loading reads it back.
	 */
	private void givenSavedClips() {
		givenClipSaves();
		when(clipRepository.findById(anyLong())).thenAnswer(invocation ->
				Optional.ofNullable(clips.get(invocation.<Long>getArgument(0))));
	}

	/**
	 * Saving keeps the clip in {@link #clips}, giving a new clip the next free id.
	 */
	private void givenClipSaves() {
		when(clipRepository.save(any(ComicAudioClip.class))).thenAnswer(invocation -> {
			ComicAudioClip clip = invocation.getArgument(0);
			if (clip.getId() == null) {
				clip.setId(clips.keySet().stream().mapToLong(Long::longValue).max().orElse(0) + 1);
			}
			clips.put(clip.getId(), clip);
			return clip;
		});
	}

	private void givenSpeech(String voice, String text, String delivery, int durationMs) {
		var characters = text.length();
		when(speechClient.synthesize(voice, text, delivery)).thenReturn(new SynthesizedSpeech(AUDIO, "audio/mpeg",
				durationMs, characters));
		var baseName = switch (voice) {
			case NARRATOR -> "comic_100_p0_n";
			case DARCY_VOICE -> "comic_100_p0_l0";
			default -> "comic_100_p1_l0";
		};
		when(storage.store(BOOK_ID, baseName, AUDIO, "audio/mpeg")).thenReturn(baseName + ".mp3");
	}

	private static ComicAudioClip readyClip(Long id, Long panelId, Integer lineIndex, String hash) {
		var panelIndex = panelId == 200L ? 0 : 1;
		return ComicAudioClip.builder().id(id).comicId(COMIC_ID).bookId(BOOK_ID).panelId(panelId).lineIndex(lineIndex)
				.voiceId("v").model(MODEL).textHash(hash).status(AudioClipStatus.READY)
				.fileName(NarrationSegments.baseName(COMIC_ID, panelIndex, lineIndex) + ".mp3")
				.mimeType("audio/mpeg").durationMs(1000).build();
	}

	private static String hash(String voice, String delivery, String text) {
		return NarrationSegments.hash(voice, MODEL, delivery, text);
	}

	private static NarrationSegmentDto segment(Long clipId, Long panelId, int panelIndex, Integer lineIndex,
											   SegmentKind kind, String speaker, SegmentStatus status) {
		return NarrationSegmentDto.builder().clipId(clipId).panelId(panelId).panelIndex(panelIndex)
				.lineIndex(lineIndex).kind(kind).speakerName(speaker).status(status).build();
	}

	private static NarrationSegmentDto ready(Long clipId, Long panelId, int panelIndex, Integer lineIndex,
											 SegmentKind kind, String speaker, String hash, int durationMs) {
		var dto = segment(clipId, panelId, panelIndex, lineIndex, kind, speaker, SegmentStatus.READY);
		dto.setAudioUrl("/api/audio-clips/" + clipId + "?v=" + hash.substring(0, 8));
		dto.setDurationMs(durationMs);
		return dto;
	}
}
