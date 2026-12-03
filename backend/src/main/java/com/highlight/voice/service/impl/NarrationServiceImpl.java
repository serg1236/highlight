package com.highlight.voice.service.impl;

import com.highlight.entity.Comic;
import com.highlight.entity.ComicPanel;
import com.highlight.entity.ComicPanelImage;
import com.highlight.entity.ComicPanelLine;
import com.highlight.entity.ComicStatus;
import com.highlight.entity.ImageStatus;
import com.highlight.exception.ConflictException;
import com.highlight.exception.ResourceNotFoundException;
import com.highlight.repository.ComicPanelImageRepository;
import com.highlight.repository.ComicPanelLineRepository;
import com.highlight.repository.ComicPanelRepository;
import com.highlight.repository.ComicRepository;
import com.highlight.service.support.ArchivedBookGuard;
import com.highlight.service.support.ImageStorage;
import com.highlight.voice.ai.SpeechSynthesisClient;
import com.highlight.voice.config.VoiceConfig;
import com.highlight.voice.config.VoiceProperties;
import com.highlight.voice.dto.AudioClipContent;
import com.highlight.voice.dto.NarrationDto;
import com.highlight.voice.dto.NarrationSegmentDto;
import com.highlight.voice.dto.NarrationStatus;
import com.highlight.voice.dto.SegmentKind;
import com.highlight.voice.dto.SegmentStatus;
import com.highlight.voice.entity.AudioClipStatus;
import com.highlight.voice.entity.ComicAudioClip;
import com.highlight.voice.repository.ComicAudioClipRepository;
import com.highlight.voice.service.NarrationService;
import com.highlight.voice.service.support.AiVoiceCaster;
import com.highlight.voice.service.support.CastingRequest;
import com.highlight.voice.service.support.NarrationSegments;
import com.highlight.voice.service.support.NarrationSegments.Segment;
import com.highlight.voice.service.support.NarrationSegments.SegmentKey;
import com.highlight.voice.service.support.VoiceCaster;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Plans a comic's narration from its panels, lines and lettering, and generates the clips that are missing, out of
 * date or failed, one speech call per clip on the speech executor. Speaking characters without a voice are first
 * given one by Claude from the voice library, on the casting executor; whoever it leaves without a voice is cast
 * from the configured pools. A clip is out of date when its segment's hash (voice,
 * model, delivery and spoken text) differs from the hash it was generated for.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NarrationServiceImpl implements NarrationService {

	static final String NOT_CONFIGURED = "Voice narration is not configured; set ELEVENLABS_API_KEY";

	static final int MAX_ERROR_LENGTH = 1000;

	private static final int URL_HASH_LENGTH = 8;

	static final int MAX_SAMPLE_LINES = 5;

	private static final EnumSet<SegmentStatus> TO_GENERATE = EnumSet.of(SegmentStatus.MISSING, SegmentStatus.STALE,
			SegmentStatus.FAILED);

	private final ComicRepository comicRepository;

	private final ComicPanelRepository panelRepository;

	private final ComicPanelLineRepository lineRepository;

	private final ComicPanelImageRepository panelImageRepository;

	private final ComicAudioClipRepository clipRepository;

	private final VoiceCaster voiceCaster;

	private final SpeechSynthesisClient speechClient;

	private final ImageStorage storage;

	private final VoiceProperties properties;

	private final ArchivedBookGuard archivedBookGuard;

	@Qualifier(VoiceConfig.SPEECH_EXECUTOR)
	private final Executor speechExecutor;

	private final AiVoiceCaster aiVoiceCaster;

	@Qualifier(VoiceConfig.CASTING_EXECUTOR)
	private final Executor castingExecutor;

	/**
	 * Comics whose characters are being cast; their clips are queued once casting ends.
	 */
	private final Set<Long> castingComics = ConcurrentHashMap.newKeySet();

	@Override
	public NarrationDto get(Long comicId) {
		var comic = requireReadyComic(comicId);
		return toDto(comicId, plan(comic, false).segments());
	}

	/**
	 * Synchronized, so two requests for one comic cannot queue the same clip twice; it only writes rows and queues
	 * jobs, the Claude and speech calls run on their executors.
	 */
	@Override
	public synchronized NarrationDto prepare(Long comicId) {
		if (!properties.enabled()) {
			throw new ConflictException(NOT_CONFIGURED);
		}
		var comic = requireReadyComic(comicId);
		archivedBookGuard.requireNotArchived(comic.getBookId());
		if (castingComics.contains(comicId)) {
			return toDto(comicId, plan(comic, false).segments());
		}
		var uncast = properties.castingEnabled() ? uncastSpeakers(comic) : Map.<Long, List<String>>of();
		if (!uncast.isEmpty()) {
			castingComics.add(comicId);
			var requests = uncast.entrySet().stream()
					.map(entry -> new CastingRequest(entry.getKey(), null, entry.getValue(), false))
					.toList();
			CompletableFuture.runAsync(() -> castThenQueue(comicId, comic.getBookId(), requests), castingExecutor);
			log.info("Narration casting queued: comicId={}, characters={}", comicId, uncast.keySet());
			return toDto(comicId, plan(comic, false).segments());
		}
		return queueClips(comic);
	}

	/**
	 * Casts with Claude, then queues the clips; characters Claude could not cast get a pool voice while queueing. The
	 * comic counts as casting until its clips are queued, so its status goes straight from CASTING to GENERATING.
	 */
	private void castThenQueue(Long comicId, Long bookId, List<CastingRequest> requests) {
		try {
			var cast = aiVoiceCaster.cast(bookId, requests);
			log.info("Narration casting finished: comicId={}, requested={}, cast={}", comicId, requests.size(),
					cast.size());
		} catch (RuntimeException e) {
			log.error("Narration casting failed, using pool voices: comicId={}, bookId={}", comicId, bookId, e);
		}
		try {
			synchronized (this) {
				queueClips(requireReadyComic(comicId));
			}
		} catch (RuntimeException e) {
			log.error("Narration not queued after casting: comicId={}", comicId, e);
		} finally {
			castingComics.remove(comicId);
		}
	}

	/**
	 * Speaking catalogue characters without a voice, with up to {@value #MAX_SAMPLE_LINES} of their lines.
	 */
	private Map<Long, List<String>> uncastSpeakers(Comic comic) {
		var lines = segments(comic).stream()
				.filter(segment -> segment.speakerCharacterId() != null)
				.collect(Collectors.groupingBy(Segment::speakerCharacterId, LinkedHashMap::new,
						Collectors.mapping(Segment::text, Collectors.toList())));
		var cast = voiceCaster.currentVoices(List.copyOf(lines.keySet()));
		var uncast = new LinkedHashMap<Long, List<String>>();
		lines.forEach((characterId, texts) -> {
			if (!cast.containsKey(characterId)) {
				uncast.put(characterId, texts.stream().distinct().limit(MAX_SAMPLE_LINES).toList());
			}
		});
		return uncast;
	}

	private NarrationDto queueClips(Comic comic) {
		var comicId = comic.getId();
		var plan = plan(comic, true);
		removeClips(comic, plan.orphans());
		var jobs = new ArrayList<SpeechJob>();
		for (var planned : plan.segments()) {
			if (TO_GENERATE.contains(planned.status())) {
				jobs.add(queue(comic, planned));
			}
		}
		jobs.forEach(job -> CompletableFuture.runAsync(() -> generate(job), speechExecutor));
		log.info("Narration queued: comicId={}, segments={}, clips={}", comicId, plan.segments().size(), jobs.size());
		return toDto(comicId, plan(comic, false).segments());
	}

	@Override
	public AudioClipContent getClipAudio(Long clipId) {
		var clip = clipRepository.findById(clipId)
				.filter(found -> found.getStatus() == AudioClipStatus.READY && found.getFileName() != null)
				.orElseThrow(() -> new ResourceNotFoundException("Audio clip " + clipId + " not found"));
		return new AudioClipContent(storage.read(clip.getBookId(), clip.getFileName()), clip.getMimeType());
	}

	private Comic requireReadyComic(Long comicId) {
		var comic = comicRepository.findById(comicId)
				.orElseThrow(() -> new ResourceNotFoundException("Comic " + comicId + " not found"));
		if (comic.getStatus() != ComicStatus.READY) {
			throw new ConflictException("Comic " + comicId + " is " + comic.getStatus() + "; give it a voice once it "
										+ "is READY");
		}
		return comic;
	}

	/**
	 * Matches the comic's segments with their clips.
	 *
	 * @param cast whether characters without a voice are cast now; otherwise their segments count as missing
	 */
	private Plan plan(Comic comic, boolean cast) {
		var segments = segments(comic);
		var speakerIds = segments.stream().map(Segment::speakerCharacterId).filter(Objects::nonNull).toList();
		var voices = cast ? voiceCaster.castVoices(comic.getBookId(), speakerIds)
				: voiceCaster.currentVoices(speakerIds);
		var clips = clipRepository.findAllByComicId(comic.getId()).stream()
				.collect(Collectors.toMap(clip -> new SegmentKey(clip.getPanelId(), clip.getLineIndex()),
						Function.identity()));
		var planned = segments.stream()
				.map(segment -> planned(segment, voiceOf(segment, voices, cast), clips.get(segment.key())))
				.toList();
		var keys = new HashSet<>(segments.stream().map(Segment::key).toList());
		var orphans = clips.entrySet().stream()
				.filter(entry -> !keys.contains(entry.getKey()))
				.map(Map.Entry::getValue)
				.toList();
		return new Plan(planned, orphans);
	}

	private List<Segment> segments(Comic comic) {
		var panels = panelRepository.findAllByComicIdOrderByPanelIndex(comic.getId());
		var panelIds = panels.stream().map(ComicPanel::getId).toList();
		var lines = lineRepository.findAllByPanelIdInOrderByPanelIdAscLineIndexAsc(panelIds).stream()
				.collect(Collectors.groupingBy(ComicPanelLine::getPanelId));
		return NarrationSegments.build(panels, lines, currentImages(comic.getId()));
	}

	/**
	 * The image each panel shows: its highest READY version.
	 */
	private Map<Long, ComicPanelImage> currentImages(Long comicId) {
		return panelImageRepository.findAllByComicIdOrderByPanelIdAscVersionAsc(comicId).stream()
				.filter(image -> image.getStatus() == ImageStatus.READY)
				.collect(Collectors.toMap(ComicPanelImage::getPanelId, Function.identity(),
						(older, newer) -> newer.getVersion() > older.getVersion() ? newer : older));
	}

	/**
	 * Null for a character not cast yet when {@code cast} is false. A speaker whose character was deleted while
	 * casting speaks like one outside the catalogue.
	 */
	private String voiceOf(Segment segment, Map<Long, String> voices, boolean cast) {
		if (segment.kind() == SegmentKind.NARRATION) {
			return voiceCaster.narratorVoice();
		}
		if (segment.speakerCharacterId() == null) {
			return voiceCaster.voiceOfUnknown(segment.speakerName());
		}
		var voice = voices.get(segment.speakerCharacterId());
		return voice == null && cast ? voiceCaster.voiceOfUnknown(segment.speakerName()) : voice;
	}

	private PlannedSegment planned(Segment segment, String voiceId, ComicAudioClip clip) {
		var hash = voiceId == null ? null
				: NarrationSegments.hash(voiceId, speechClient.model(), segment.delivery(), segment.text());
		return new PlannedSegment(segment, voiceId, hash, clip, status(clip, hash));
	}

	private static SegmentStatus status(ComicAudioClip clip, String hash) {
		if (clip == null) {
			return SegmentStatus.MISSING;
		}
		return switch (clip.getStatus()) {
			case PENDING -> SegmentStatus.PENDING;
			case GENERATING -> SegmentStatus.GENERATING;
			case FAILED -> SegmentStatus.FAILED;
			case READY -> clip.getTextHash().equals(hash) ? SegmentStatus.READY : SegmentStatus.STALE;
		};
	}

	/**
	 * Marks the segment's clip PENDING with what it will say; an existing clip keeps its file until the new audio
	 * replaces it.
	 */
	private SpeechJob queue(Comic comic, PlannedSegment planned) {
		var segment = planned.segment();
		var clip = planned.clip() == null
				? ComicAudioClip.builder()
						.comicId(comic.getId())
						.bookId(comic.getBookId())
						.panelId(segment.panelId())
						.lineIndex(segment.lineIndex())
						.build()
				: planned.clip();
		clip.setVoiceId(planned.voiceId());
		clip.setModel(speechClient.model());
		clip.setTextHash(planned.hash());
		clip.setStatus(AudioClipStatus.PENDING);
		clip.setErrorMessage(null);
		var saved = clipRepository.save(clip);
		return new SpeechJob(saved.getId(), comic.getId(), comic.getBookId(), segment.panelIndex(),
				segment.lineIndex(), planned.voiceId(), segment.text(), segment.delivery(),
				NarrationSegments.baseName(comic.getId(), segment.panelIndex(), segment.lineIndex()));
	}

	/**
	 * Clips of lines that no longer exist, or the reader emptied, and of narration the panel no longer has.
	 */
	private void removeClips(Comic comic, Collection<ComicAudioClip> orphans) {
		for (var clip : orphans) {
			if (clip.getFileName() != null) {
				storage.delete(comic.getBookId(), clip.getFileName());
			}
			clipRepository.delete(clip);
			log.info("Audio clip removed: clipId={}, comicId={}, panelId={}, lineIndex={}", clip.getId(),
					comic.getId(), clip.getPanelId(), clip.getLineIndex());
		}
	}

	private void generate(SpeechJob job) {
		var clip = clipRepository.findById(job.clipId()).orElse(null);
		if (clip == null) {
			log.info("Audio clip gone before generation: clipId={}, comicId={}", job.clipId(), job.comicId());
			return;
		}
		try {
			clip.setStatus(AudioClipStatus.GENERATING);
			clipRepository.save(clip);
			var speech = speechClient.synthesize(job.voiceId(), job.text(), job.delivery());
			var fileName = storage.store(job.bookId(), job.baseName(), speech.bytes(), speech.mimeType());
			clip.setStatus(AudioClipStatus.READY);
			clip.setFileName(fileName);
			clip.setMimeType(speech.mimeType());
			clip.setDurationMs(speech.durationMs());
			clip.setCharacters(speech.characters());
			clip.setCostUsd(properties.pricing().cost(speech.characters()));
			clip.setErrorMessage(null);
			clipRepository.save(clip);
			log.info("Audio clip ready: clipId={}, comicId={}, panelIndex={}, lineIndex={}, characters={}, "
					 + "durationMs={}", job.clipId(), job.comicId(), job.panelIndex(), job.lineIndex(),
					speech.characters(), speech.durationMs());
		} catch (RuntimeException e) {
			log.error("Audio clip failed: clipId={}, comicId={}, panelIndex={}, lineIndex={}, voiceId={}", job.clipId(),
					job.comicId(), job.panelIndex(), job.lineIndex(), job.voiceId(), e);
			clip.setStatus(AudioClipStatus.FAILED);
			clip.setErrorMessage(truncate(e.getClass().getSimpleName() + ": " + e.getMessage()));
			saveQuietly(clip);
		}
	}

	/**
	 * The comic may have been deleted while its clip was generated; then there is nothing left to mark.
	 */
	private void saveQuietly(ComicAudioClip clip) {
		try {
			clipRepository.save(clip);
		} catch (RuntimeException e) {
			log.warn("Audio clip state not saved: clipId={}, comicId={}, reason={}", clip.getId(), clip.getComicId(),
					e.getMessage());
		}
	}

	private NarrationDto toDto(Long comicId, List<PlannedSegment> segments) {
		var cost = segments.stream()
				.map(PlannedSegment::clip)
				.filter(Objects::nonNull)
				.map(ComicAudioClip::getCostUsd)
				.reduce(BigDecimal.ZERO, BigDecimal::add);
		return NarrationDto.builder()
				.comicId(comicId)
				.status(castingComics.contains(comicId) ? NarrationStatus.CASTING
						: overall(segments.stream().map(PlannedSegment::status).toList()))
				.costUsd(cost)
				.segments(segments.stream().map(NarrationServiceImpl::toSegmentDto).toList())
				.build();
	}

	private static NarrationStatus overall(List<SegmentStatus> statuses) {
		if (statuses.stream().anyMatch(status -> status == SegmentStatus.PENDING
												 || status == SegmentStatus.GENERATING)) {
			return NarrationStatus.GENERATING;
		}
		if (statuses.contains(SegmentStatus.FAILED)) {
			return NarrationStatus.FAILED;
		}
		if (!statuses.isEmpty() && statuses.stream().allMatch(status -> status == SegmentStatus.MISSING)) {
			return NarrationStatus.NONE;
		}
		if (statuses.contains(SegmentStatus.MISSING) || statuses.contains(SegmentStatus.STALE)) {
			return NarrationStatus.OUTDATED;
		}
		return NarrationStatus.READY;
	}

	private static NarrationSegmentDto toSegmentDto(PlannedSegment planned) {
		var segment = planned.segment();
		var clip = planned.clip();
		var playable = clip != null && clip.getStatus() == AudioClipStatus.READY && clip.getFileName() != null;
		return NarrationSegmentDto.builder()
				.clipId(clip == null ? null : clip.getId())
				.panelId(segment.panelId())
				.panelIndex(segment.panelIndex())
				.lineIndex(segment.lineIndex())
				.kind(segment.kind())
				.speakerName(segment.speakerName())
				.status(planned.status())
				.audioUrl(playable ? "/api/audio-clips/" + clip.getId() + "?v="
									 + clip.getTextHash().substring(0, URL_HASH_LENGTH) : null)
				.durationMs(playable ? clip.getDurationMs() : null)
				.build();
	}

	private static String truncate(String message) {
		return message.length() <= MAX_ERROR_LENGTH ? message : message.substring(0, MAX_ERROR_LENGTH);
	}

	/**
	 * @param voiceId null when the speaker has no voice yet
	 * @param hash    null when the speaker has no voice yet
	 * @param clip    null when the segment has no clip
	 */
	private record PlannedSegment(Segment segment, String voiceId, String hash, ComicAudioClip clip,
								  SegmentStatus status) {
	}

	private record Plan(List<PlannedSegment> segments, List<ComicAudioClip> orphans) {
	}

	private record SpeechJob(Long clipId, Long comicId, Long bookId, int panelIndex, Integer lineIndex,
							 String voiceId, String text, String delivery, String baseName) {
	}
}
