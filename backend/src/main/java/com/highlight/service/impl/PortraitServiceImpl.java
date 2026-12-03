package com.highlight.service.impl;

import com.highlight.ai.*;
import com.highlight.ai.ImageGenerationClient.SourceImage;
import com.highlight.ai.PortraitDescriptionInput.SettingSummary;
import com.highlight.ai.PortraitDescriptionInput.Trait;
import com.highlight.config.AppConfig;
import com.highlight.config.ImageProperties;
import com.highlight.config.PortraitProperties;
import com.highlight.dto.PortraitDto;
import com.highlight.dto.PortraitImage;
import com.highlight.dto.PortraitRequestResult;
import com.highlight.entity.*;
import com.highlight.exception.ConflictException;
import com.highlight.exception.ResourceNotFoundException;
import com.highlight.repository.*;
import com.highlight.service.PortraitService;
import com.highlight.service.support.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;

/**
 * Generates portraits one job per image on the portrait executor. A job describes the character with Claude
 * (base and look), draws or edits the image with the image model, stores the file and records the cost. Every
 * failure marks only that portrait FAILED.
 */
@Slf4j
@Service
public class PortraitServiceImpl implements PortraitService {

	private static final int BASE_OFFSET = 0;

	private static final int MAX_ERROR_LENGTH = 1000;

	private static final int SPEAKING_SCENE_WEIGHT = 2;

	private static final TokenUsage NO_USAGE = new TokenUsage(0, 0);

	private static final Set<BookStatus> ACCEPTING_STATUSES = EnumSet.of(BookStatus.GENERATING_CHARACTERS,
			BookStatus.READY);

	private final CharacterPortraitRepository portraitRepository;

	private final ImageStyleRepository styleRepository;

	private final BookRepository bookRepository;

	private final BookCharacterRepository characterRepository;

	private final BookSettingRepository settingRepository;

	private final PortraitSubjectLoader subjectLoader;

	private final PortraitDescriptionClient descriptionClient;

	private final ImageGenerationClient imageClient;

	private final ImageStorage imageStorage;

	private final CostCalculator costCalculator;

	private final ArchivedBookGuard archivedBookGuard;

	private final ImageProperties imageProperties;

	private final PortraitProperties portraitProperties;

	private final Executor portraitExecutor;

	/**
	 * Completes when the portrait's job has finished, whatever its outcome. Registered when a portrait is reserved
	 * and removed when its job ends.
	 */
	private final Map<Long, CompletableFuture<Void>> inFlight = new ConcurrentHashMap<>();

	public PortraitServiceImpl(CharacterPortraitRepository portraitRepository, ImageStyleRepository styleRepository,
							   BookRepository bookRepository, BookCharacterRepository characterRepository,
							   BookSettingRepository settingRepository, PortraitSubjectLoader subjectLoader,
							   PortraitDescriptionClient descriptionClient, ImageGenerationClient imageClient,
							   ImageStorage imageStorage, CostCalculator costCalculator,
							   ArchivedBookGuard archivedBookGuard,
							   ImageProperties imageProperties, PortraitProperties portraitProperties,
							   @Qualifier(AppConfig.PORTRAIT_EXECUTOR) Executor portraitExecutor) {
		this.portraitRepository = portraitRepository;
		this.styleRepository = styleRepository;
		this.bookRepository = bookRepository;
		this.characterRepository = characterRepository;
		this.settingRepository = settingRepository;
		this.subjectLoader = subjectLoader;
		this.descriptionClient = descriptionClient;
		this.imageClient = imageClient;
		this.imageStorage = imageStorage;
		this.costCalculator = costCalculator;
		this.archivedBookGuard = archivedBookGuard;
		this.imageProperties = imageProperties;
		this.portraitProperties = portraitProperties;
		this.portraitExecutor = portraitExecutor;
	}

	@Override
	public void generateInitial(Long bookId) {
		try {
			var status = bookRepository.findById(bookId).map(Book::getStatus).orElse(null);
			if (status != BookStatus.GENERATING_CHARACTERS) {
				log.info("Eager portraits skipped: bookId={}, status={}", bookId, status);
				return;
			}
			var subjects = selectEager(subjectLoader.loadBook(bookId));
			log.info("Eager portraits started: bookId={}, characters={}", bookId, subjects.size());
			var ids = subjects.stream().map(subject -> reserveBase(subject).getId()).toList();
			CompletableFuture.allOf(ids.stream()
					.map(id -> submit(List.of(id)))
					.toArray(CompletableFuture[]::new)).join();
			finishBook(bookId, ids);
		} catch (RuntimeException e) {
			log.error("Eager portraits failed: bookId={}", bookId, e);
			finishBookAfterError(bookId, e);
		}
	}

	@Override
	public List<PortraitDto> getPortraits(Long characterId) {
		if (!characterRepository.existsById(characterId)) {
			throw new ResourceNotFoundException("Character " + characterId + " not found");
		}
		return portraitRepository.findAllByCharacterIdOrderByStoryOffsetAscVersionAsc(characterId).stream()
				.map(PortraitServiceImpl::toDto)
				.toList();
	}

	@Override
	public PortraitRequestResult requestPortrait(Long characterId, Integer offset) {
		var subject = subjectLoader.load(characterId);
		archivedBookGuard.requireNotArchived(subject.bookId());
		requireAccepting(subject.bookId());
		var slot = offset == null ? BASE_OFFSET : slotOf(subject, offset);
		var ready = latestReady(characterId, slot);
		if (ready.isPresent()) {
			return new PortraitRequestResult(toDto(ready.get()), false);
		}
		var running = newest(characterId, slot).filter(PortraitServiceImpl::inProgress);
		if (running.isPresent()) {
			return new PortraitRequestResult(toDto(running.get()), true);
		}
		if (slot == BASE_OFFSET) {
			var base = reserveBase(subject);
			submit(List.of(base.getId()));
			return new PortraitRequestResult(toDto(base), true);
		}
		return new PortraitRequestResult(toDto(queueLook(subject, slot)), true);
	}

	@Override
	public CompletableFuture<PortraitDto> ensurePortrait(Long characterId, int offset) {
		var subject = subjectLoader.load(characterId);
		requireAccepting(subject.bookId());
		return ensureSlot(subject, slotOf(subject, offset), true);
	}

	@Override
	public PortraitDto edit(Long portraitId, String prompt) {
		var source = portraitRepository.findById(portraitId)
				.orElseThrow(() -> new ResourceNotFoundException("Portrait " + portraitId + " not found"));
		archivedBookGuard.requireNotArchived(source.getBookId());
		requireAccepting(source.getBookId());
		if (source.getStatus() != PortraitStatus.READY) {
			throw new ConflictException("Portrait " + portraitId + " is " + source.getStatus()
										+ "; only a READY portrait can be edited");
		}
		var change = prompt.strip();
		var description = source.getDescription() == null ? "User change: " + change
				: source.getDescription() + "\nUser change: " + change;
		var edit = reserve(CharacterPortrait.builder()
				.bookId(source.getBookId())
				.kind(PortraitKind.EDIT)
				.parentId(source.getId())
				.description(description)
				.userPrompt(change)
				.invented(source.isInvented()), source.getCharacterId(), source.getStoryOffset());
		submit(List.of(edit.getId()));
		log.info("Portrait edit queued: portraitId={}, sourceId={}, characterId={}, version={}", edit.getId(),
				source.getId(), source.getCharacterId(), edit.getVersion());
		return toDto(edit);
	}

	@Override
	public PortraitImage getImage(Long portraitId) {
		var portrait = portraitRepository.findById(portraitId)
				.filter(found -> found.getStatus() == PortraitStatus.READY)
				.orElseThrow(() -> new ResourceNotFoundException("Portrait " + portraitId + " has no image"));
		return new PortraitImage(imageStorage.read(portrait.getBookId(), portrait.getFileName()),
				portrait.getMimeType());
	}

	/**
	 * A character whose appearance the book never describes still qualifies when it has clothing or a role: the
	 * description then infers the looks from them, and the portrait is marked invented.
	 */
	private List<PortraitSubject> selectEager(List<PortraitSubject> subjects) {
		return subjects.stream()
				.filter(subject -> subject.sceneCount() >= portraitProperties.minScenes())
				.filter(subject -> CharacterStates.hasLocatedObservation(subject.observations()))
				.sorted(Comparator.comparingInt(PortraitServiceImpl::significance).reversed()
						.thenComparing(PortraitSubject::sceneCount, Comparator.reverseOrder())
						.thenComparing(PortraitSubject::characterId))
				.limit(portraitProperties.eagerCount())
				.toList();
	}

	private static int significance(PortraitSubject subject) {
		return subject.speakingSceneCount() * SPEAKING_SCENE_WEIGHT + subject.sceneCount();
	}

	/**
	 * A look's slot is the change point of the state at {@code offset}; a state that has not changed since the
	 * base portrait's offset is shown by the base.
	 */
	private static int slotOf(PortraitSubject subject, int offset) {
		var changePoint = CharacterStates.changePoint(subject.observations(), subject.scenes(), offset);
		return changePoint <= subject.baseOffset() ? BASE_OFFSET : changePoint;
	}

	/**
	 * Waits for an in-progress base before queueing a look, then checks the slot again once; a base that failed
	 * meanwhile is reserved again by {@link #queueLook}.
	 */
	private CompletableFuture<PortraitDto> ensureSlot(PortraitSubject subject, int slot, boolean mayWaitForBase) {
		var characterId = subject.characterId();
		var ready = latestReady(characterId, slot);
		if (ready.isPresent()) {
			return CompletableFuture.completedFuture(toDto(ready.get()));
		}
		var running = newest(characterId, slot).filter(PortraitServiceImpl::inProgress);
		if (running.isPresent()) {
			return completion(running.get().getId());
		}
		if (slot == BASE_OFFSET) {
			var base = reserveBase(subject);
			submit(List.of(base.getId()));
			return completion(base.getId());
		}
		var runningBase = newest(characterId, BASE_OFFSET).filter(PortraitServiceImpl::inProgress);
		if (runningBase.isPresent() && mayWaitForBase) {
			return completion(runningBase.get().getId())
					.thenCompose(base -> ensureSlot(subject, slot, false));
		}
		return completion(queueLook(subject, slot).getId());
	}

	/**
	 * The portrait as stored once its job has finished; at once when no job of it is running.
	 */
	private CompletableFuture<PortraitDto> completion(Long portraitId) {
		var job = inFlight.getOrDefault(portraitId, CompletableFuture.completedFuture(null));
		return job.thenApply(ignored -> portraitRepository.findById(portraitId)
				.map(PortraitServiceImpl::toDto)
				.orElseThrow(() -> new ResourceNotFoundException("Portrait " + portraitId + " not found")));
	}

	private CharacterPortrait queueLook(PortraitSubject subject, int slot) {
		var characterId = subject.characterId();
		var jobs = new ArrayList<Long>();
		var base = latestReady(characterId, BASE_OFFSET);
		Long parentId;
		if (base.isPresent()) {
			parentId = base.get().getId();
		} else if (newest(characterId, BASE_OFFSET).filter(PortraitServiceImpl::inProgress).isPresent()) {
			throw new ConflictException("The base portrait of character " + characterId
										+ " is still being generated; request the look again when it is READY");
		} else {
			parentId = reserveBase(subject).getId();
			jobs.add(parentId);
		}
		var look = reserve(CharacterPortrait.builder()
				.bookId(subject.bookId())
				.kind(PortraitKind.LOOK)
				.parentId(parentId)
				.invented(!CharacterStates.hasLocatedAppearance(subject.observations())), characterId, slot);
		jobs.add(look.getId());
		submit(jobs);
		log.info("Portrait look queued: portraitId={}, characterId={}, storyOffset={}, parentId={}", look.getId(),
				characterId, slot, parentId);
		return look;
	}

	private CharacterPortrait reserveBase(PortraitSubject subject) {
		return reserve(CharacterPortrait.builder()
				.bookId(subject.bookId())
				.kind(PortraitKind.BASE)
				.invented(!CharacterStates.hasLocatedAppearance(subject.observations())), subject.characterId(),
				BASE_OFFSET);
	}

	/**
	 * Saves the next version of the slot. Synchronized so two requests never pick the same version; the unique
	 * constraint on the slot and version backs this up.
	 */
	private synchronized CharacterPortrait reserve(CharacterPortrait.CharacterPortraitBuilder builder,
												   Long characterId, int storyOffset) {
		var version = newest(characterId, storyOffset).map(newest -> newest.getVersion() + 1).orElse(1);
		var portrait = portraitRepository.save(builder
				.characterId(characterId)
				.storyOffset(storyOffset)
				.version(version)
				.status(PortraitStatus.PENDING)
				.build());
		inFlight.put(portrait.getId(), new CompletableFuture<>());
		return portrait;
	}

	/**
	 * Runs the jobs one after another, so a look waits for the base it is edited from.
	 */
	private CompletableFuture<Void> submit(List<Long> portraitIds) {
		return CompletableFuture.runAsync(() -> portraitIds.forEach(this::runTracked), portraitExecutor);
	}

	private void runTracked(Long portraitId) {
		try {
			runJob(portraitId);
		} finally {
			var job = inFlight.remove(portraitId);
			if (job != null) {
				job.complete(null);
			}
		}
	}

	private void runJob(Long portraitId) {
		CharacterPortrait portrait = null;
		try {
			portrait = portraitRepository.findById(portraitId)
					.orElseThrow(() -> new ResourceNotFoundException("Portrait " + portraitId + " not found"));
			portrait.setStatus(PortraitStatus.GENERATING);
			portrait = portraitRepository.save(portrait);
			var style = styleRepository.findFirstByOrderByIdAsc()
					.orElseThrow(() -> new IllegalStateException("No image style is configured"));
			portrait.setStyleId(style.getId());
			var usage = portrait.getKind() == PortraitKind.EDIT ? NO_USAGE : describe(portrait);
			var image = switch (portrait.getKind()) {
				case BASE -> imageClient.generate(PortraitPrompts.base(style.getPrompt(), portrait.getDescription()));
				case LOOK -> imageClient.edit(PortraitPrompts.look(style.getPrompt(), portrait.getDescription()),
						sourceOf(portrait));
				case EDIT -> imageClient.edit(PortraitPrompts.edit(style.getPrompt(), portrait.getUserPrompt()),
						sourceOf(portrait));
			};
			complete(portrait, image, usage);
		} catch (Exception e) {
			log.error("Portrait generation failed: portraitId={}, bookId={}, characterId={}", portraitId,
					portrait == null ? null : portrait.getBookId(),
					portrait == null ? null : portrait.getCharacterId(), e);
			markFailed(portraitId, e);
		}
	}

	private TokenUsage describe(CharacterPortrait portrait) {
		var subject = subjectLoader.load(portrait.getCharacterId());
		var offset = portrait.getKind() == PortraitKind.BASE ? subject.baseOffset() : portrait.getStoryOffset();
		var state = CharacterStates.stateAt(subject.observations(), subject.scenes(), offset);
		var setting = settingRepository.findById(portrait.getBookId())
				.map(found -> new SettingSummary(found.getRealism(), found.getPeriod(), found.getRegion(),
						found.getClothingNorms(), found.getPromptLine()))
				.orElse(null);
		var input = new PortraitDescriptionInput(subject.sex(), traits(state, ObservationKind.APPEARANCE, offset),
				traits(state, ObservationKind.CLOTHING, offset), traits(state, ObservationKind.ROLE, offset), setting);
		var response = descriptionClient.describe(input);
		portrait.setDescription(response.result().visualDescription().strip());
		var invented = Objects.requireNonNullElse(response.result().inventedTraits(), List.<String>of());
		log.info("Portrait described: portraitId={}, characterId={}, storyOffset={}, observations={}, "
				 + "inventedTraits={}", portrait.getId(), portrait.getCharacterId(), offset, state.size(),
				invented.size());
		return response.usage();
	}

	/**
	 * A trait observed after {@code offset} is a fallback from later in the story and is marked so, because it may
	 * be a temporary state the character is not in yet.
	 */
	private static List<Trait> traits(List<CharacterObservation> state, ObservationKind kind, int offset) {
		return state.stream()
				.filter(observation -> observation.getKind() == kind)
				.map(observation -> new Trait(observation.getCategory(), observation.getDescription(),
						observation.isInferred(), observation.getStartOffset() > offset))
				.toList();
	}

	private SourceImage sourceOf(CharacterPortrait portrait) {
		var source = Optional.ofNullable(portrait.getParentId())
				.flatMap(portraitRepository::findById)
				.filter(parent -> parent.getStatus() == PortraitStatus.READY)
				.orElseThrow(() -> new IllegalStateException("Source portrait " + portrait.getParentId()
															 + " is not READY"));
		return new SourceImage(imageStorage.read(source.getBookId(), source.getFileName()), source.getMimeType());
	}

	private void complete(CharacterPortrait portrait, GeneratedImage image, TokenUsage descriptionUsage) {
		var fileName = imageStorage.store(portrait.getBookId(), portrait.getCharacterId(), portrait.getVersion(),
				portrait.getStoryOffset(), image.bytes(), image.mimeType());
		var descriptionCost = costCalculator.cost(descriptionUsage);
		var imageCost = imageProperties.pricing().cost(image.inputTokens(), image.outputTokens());
		portrait.setStatus(PortraitStatus.READY);
		portrait.setFileName(fileName);
		portrait.setMimeType(image.mimeType());
		portrait.setModel(imageClient.model());
		portrait.setInputTokens(image.inputTokens());
		portrait.setOutputTokens(image.outputTokens());
		portrait.setCostUsd(descriptionCost.add(imageCost));
		portrait.setErrorMessage(null);
		try {
			portraitRepository.save(portrait);
		} catch (RuntimeException e) {
			deleteOrphan(portrait, fileName);
			throw e;
		}
		bookRepository.addPortraitUsage(portrait.getBookId(), descriptionUsage.inputTokens(),
				descriptionUsage.outputTokens(), descriptionCost, imageCost);
		log.info("Portrait ready: portraitId={}, bookId={}, characterId={}, kind={}, storyOffset={}, version={}, "
				 + "file={}, costUsd={}", portrait.getId(), portrait.getBookId(), portrait.getCharacterId(),
				portrait.getKind(), portrait.getStoryOffset(), portrait.getVersion(), fileName, portrait.getCostUsd());
	}

	private void deleteOrphan(CharacterPortrait portrait, String fileName) {
		try {
			imageStorage.delete(portrait.getBookId(), fileName);
		} catch (RuntimeException e) {
			log.error("Could not delete image of unsaved portrait: portraitId={}, file={}", portrait.getId(),
					fileName, e);
		}
	}

	private void markFailed(Long portraitId, Exception cause) {
		try {
			portraitRepository.findById(portraitId).ifPresent(portrait -> {
				portrait.setStatus(PortraitStatus.FAILED);
				portrait.setErrorMessage(truncate(messageOf(cause)));
				portraitRepository.save(portrait);
			});
		} catch (RuntimeException e) {
			log.error("Could not record portrait failure: portraitId={}", portraitId, e);
		}
	}

	private void finishBook(Long bookId, List<Long> portraitIds) {
		var portraits = portraitRepository.findAllById(portraitIds).stream()
				.sorted(Comparator.comparing(CharacterPortrait::getId))
				.toList();
		var failed = portraits.stream().filter(portrait -> portrait.getStatus() == PortraitStatus.FAILED).toList();
		var errorMessage = !portraits.isEmpty() && failed.size() == portraits.size()
				? truncate("All portraits failed; first: " + failed.getFirst().getErrorMessage())
				: null;
		bookRepository.updateStatus(bookId, BookStatus.READY, errorMessage, Instant.now());
		log.info("Eager portraits finished: bookId={}, ready={}, failed={}", bookId,
				portraits.size() - failed.size(), failed.size());
	}

	/**
	 * The extracted data is complete, so the book becomes READY even when portraits could not be started.
	 */
	private void finishBookAfterError(Long bookId, Exception cause) {
		try {
			bookRepository.updateStatus(bookId, BookStatus.READY,
					truncate("Portrait generation failed: " + messageOf(cause)), Instant.now());
		} catch (RuntimeException e) {
			log.error("Could not finish book after portrait failure: bookId={}", bookId, e);
		}
	}

	private void requireAccepting(Long bookId) {
		var book = bookRepository.findById(bookId)
				.orElseThrow(() -> new ResourceNotFoundException("Book " + bookId + " not found"));
		if (!ACCEPTING_STATUSES.contains(book.getStatus())) {
			throw new ConflictException("Book " + bookId + " is " + book.getStatus()
										+ "; portraits need a finished extraction");
		}
	}

	private Optional<CharacterPortrait> latestReady(Long characterId, int storyOffset) {
		return portraitRepository.findFirstByCharacterIdAndStoryOffsetAndStatusOrderByVersionDesc(characterId,
				storyOffset, PortraitStatus.READY);
	}

	private Optional<CharacterPortrait> newest(Long characterId, int storyOffset) {
		return portraitRepository.findFirstByCharacterIdAndStoryOffsetOrderByVersionDesc(characterId, storyOffset);
	}

	private static boolean inProgress(CharacterPortrait portrait) {
		return portrait.getStatus() == PortraitStatus.PENDING || portrait.getStatus() == PortraitStatus.GENERATING;
	}

	private static String messageOf(Exception cause) {
		return cause.getClass().getSimpleName() + ": " + cause.getMessage();
	}

	private static String truncate(String message) {
		return message.length() <= MAX_ERROR_LENGTH ? message : message.substring(0, MAX_ERROR_LENGTH);
	}

	private static PortraitDto toDto(CharacterPortrait portrait) {
		return PortraitDto.builder()
				.id(portrait.getId())
				.characterId(portrait.getCharacterId())
				.kind(portrait.getKind())
				.status(portrait.getStatus())
				.storyOffset(portrait.getStoryOffset())
				.version(portrait.getVersion())
				.parentId(portrait.getParentId())
				.description(portrait.getDescription())
				.userPrompt(portrait.getUserPrompt())
				.invented(portrait.isInvented())
				.model(portrait.getModel())
				.costUsd(portrait.getCostUsd())
				.errorMessage(portrait.getErrorMessage())
				.imageUrl(portrait.getStatus() == PortraitStatus.READY ? "/api/portraits/" + portrait.getId() + "/image"
						: null)
				.createdAt(portrait.getCreatedAt())
				.updatedAt(portrait.getUpdatedAt())
				.build();
	}
}
