package com.highlight.service.impl;

import com.highlight.ai.*;
import com.highlight.ai.ComicScriptInput.CastMember;
import com.highlight.ai.ImageGenerationClient.SourceImage;
import com.highlight.config.AppConfig;
import com.highlight.config.ComicProperties;
import com.highlight.dto.*;
import com.highlight.entity.*;
import com.highlight.event.ComicDeletedEvent;
import com.highlight.exception.ConflictException;
import com.highlight.exception.InvalidRequestException;
import com.highlight.exception.NoMatchingSceneException;
import com.highlight.exception.ResourceNotFoundException;
import com.highlight.repository.*;
import com.highlight.service.ComicService;
import com.highlight.service.PortraitService;
import com.highlight.service.support.*;
import com.highlight.service.support.ComicPrompts.Figure;
import com.highlight.service.support.ComicPrompts.PanelInput;
import com.highlight.service.support.ComicPrompts.SceneLook;
import com.highlight.service.support.ComicScene.Member;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Generates comics. The request picks the scene (from a prompt, with one Claude call) and queues a job on the comic
 * executor. The job writes the script with its continuity sheet (the locations with their room layouts, the location
 * and camera side of every panel, each character's look in the scene), and the {@link ScriptReviewLoop} checks and
 * repairs its dialog. The {@link BackgroundPlanner} picks the empty
 * plates to draw, one per view the panels need, and the plate and anchor panel of every panel. The plates are drawn
 * while the job waits for the portraits of the visible characters at the scene's offset (a plate of a secondary side
 * from its location's primary plate), then a scene look for every character whose portrait does not fit the scene,
 * then the anchor panels, and then the other panels in parallel, each with its anchor as an extra reference. Image
 * calls run on the portrait executor, so they share its parallelism with portraits. A failed plate, panel or look
 * fails only itself; a panel without its plate is drawn without one. Every drawn image goes
 * through the {@link FrameDetector}: a frame is cropped away, or the image is drawn once more when cropping would lose
 * too much. A comic is drawn with its own image model (the configured default, or one picked for a redraw), priced on
 * its own.
 */
@Slf4j
@Service
public class ComicServiceImpl implements ComicService {

	private static final int MAX_ERROR_LENGTH = 1000;

	private static final int MAX_ALTERNATIVES = 2;

	private static final Duration PORTRAIT_WAIT = Duration.ofMinutes(15);

	private static final String LABELS = "ABCDEFGHIJ";

	private static final Set<BookStatus> ACCEPTING_STATUSES = EnumSet.of(BookStatus.GENERATING_CHARACTERS,
			BookStatus.READY);

	private static final Set<ComicStatus> FINISHED_STATUSES = EnumSet.of(ComicStatus.READY, ComicStatus.FAILED);

	private final ComicRepository comicRepository;

	private final ComicPanelRepository panelRepository;

	private final ComicPanelCharacterRepository panelCharacterRepository;

	private final ComicPanelLineRepository lineRepository;

	private final ComicPanelImageRepository panelImageRepository;

	private final ComicCharacterLookRepository lookRepository;

	private final ComicLocationRepository locationRepository;

	private final ComicBackgroundRepository backgroundRepository;

	private final BookRepository bookRepository;

	private final BookContentRepository contentRepository;

	private final CharacterPortraitRepository portraitRepository;

	private final ImageStyleRepository styleRepository;

	private final BookSettingRepository settingRepository;

	private final ComicSceneLoader sceneLoader;

	private final PortraitSubjectLoader subjectLoader;

	private final SceneSelectionClient selectionClient;

	private final ComicScriptClient scriptClient;

	private final ImageGenerationClient imageClient;

	private final PortraitService portraitService;

	private final ImageStorage imageStorage;

	private final QuoteLocator quoteLocator;

	private final FrameDetector frameDetector;

	private final QuietRegionFinder quietRegionFinder;

	private final ScriptReviewLoop scriptReviewLoop;

	private final PanelReviewLoop reviewLoop;

	private final CostCalculator costCalculator;

	private final ArchivedBookGuard archivedBookGuard;

	private final ComicProperties comicProperties;

	private final ApplicationEventPublisher eventPublisher;

	private final Executor comicExecutor;

	private final Executor imageExecutor;

	public ComicServiceImpl(ComicRepository comicRepository, ComicPanelRepository panelRepository,
							ComicPanelCharacterRepository panelCharacterRepository,
							ComicPanelLineRepository lineRepository, ComicPanelImageRepository panelImageRepository,
							ComicCharacterLookRepository lookRepository, ComicLocationRepository locationRepository,
							ComicBackgroundRepository backgroundRepository, BookRepository bookRepository, BookContentRepository contentRepository,
							CharacterPortraitRepository portraitRepository, ImageStyleRepository styleRepository,
							BookSettingRepository settingRepository, ComicSceneLoader sceneLoader,
							PortraitSubjectLoader subjectLoader, SceneSelectionClient selectionClient,
							ComicScriptClient scriptClient, ImageGenerationClient imageClient,
							PortraitService portraitService, ImageStorage imageStorage, QuoteLocator quoteLocator,
							FrameDetector frameDetector, QuietRegionFinder quietRegionFinder,
							ScriptReviewLoop scriptReviewLoop, PanelReviewLoop reviewLoop,
							CostCalculator costCalculator, ArchivedBookGuard archivedBookGuard,
							ComicProperties comicProperties,
							ApplicationEventPublisher eventPublisher,
							@Qualifier(AppConfig.COMIC_EXECUTOR) Executor comicExecutor,
							@Qualifier(AppConfig.PORTRAIT_EXECUTOR) Executor imageExecutor) {
		this.comicRepository = comicRepository;
		this.panelRepository = panelRepository;
		this.panelCharacterRepository = panelCharacterRepository;
		this.lineRepository = lineRepository;
		this.panelImageRepository = panelImageRepository;
		this.lookRepository = lookRepository;
		this.locationRepository = locationRepository;
		this.backgroundRepository = backgroundRepository;
		this.bookRepository = bookRepository;
		this.contentRepository = contentRepository;
		this.portraitRepository = portraitRepository;
		this.styleRepository = styleRepository;
		this.settingRepository = settingRepository;
		this.sceneLoader = sceneLoader;
		this.subjectLoader = subjectLoader;
		this.selectionClient = selectionClient;
		this.scriptClient = scriptClient;
		this.imageClient = imageClient;
		this.portraitService = portraitService;
		this.imageStorage = imageStorage;
		this.quoteLocator = quoteLocator;
		this.frameDetector = frameDetector;
		this.quietRegionFinder = quietRegionFinder;
		this.scriptReviewLoop = scriptReviewLoop;
		this.reviewLoop = reviewLoop;
		this.costCalculator = costCalculator;
		this.archivedBookGuard = archivedBookGuard;
		this.comicProperties = comicProperties;
		this.eventPublisher = eventPublisher;
		this.comicExecutor = comicExecutor;
		this.imageExecutor = imageExecutor;
	}

	@Override
	public ComicCreatedDto create(Long bookId, ComicRequest request) {
		requireAccepting(bookId);
		var prompt = request.getPrompt() == null || request.getPrompt().isBlank() ? null : request.getPrompt().strip();
		Selection selection = null;
		ComicScene scene;
		if (request.getSceneId() != null) {
			scene = sceneLoader.load(request.getSceneId());
			if (!scene.bookId().equals(bookId)) {
				throw new ResourceNotFoundException("Scene " + request.getSceneId() + " not found in book " + bookId);
			}
		} else {
			selection = select(bookId, prompt);
			scene = selection.scene();
		}
		if (scene.startOffset() == null || scene.endOffset() == null) {
			throw new ConflictException("Scene " + scene.sceneId() + " has no located text; choose another scene");
		}
		var comic = comicRepository.save(Comic.builder()
				.bookId(bookId)
				.sceneId(scene.sceneId())
				.userPrompt(prompt)
				.requestedPanelCount(request.getPanelCount())
				.selectionReason(selection == null ? null : selection.reason())
				.imageModel(comicProperties.image().model())
				.status(ComicStatus.PENDING)
				.build());
		if (selection != null) {
			recordUsage(comic, selection.usage(), costCalculator.cost(selection.usage()), BigDecimal.ZERO);
		}
		var comicId = comic.getId();
		CompletableFuture.runAsync(() -> runComic(comicId), comicExecutor);
		log.info("Comic queued: comicId={}, bookId={}, sceneId={}, sceneIndex={}, panelCount={}, selected={}",
				comicId, bookId, scene.sceneId(), scene.sceneIndex(), request.getPanelCount(), selection != null);
		return ComicCreatedDto.builder()
				.comic(toDto(comic, List.of(), null, null))
				.scene(selection == null ? null : selection.chosen())
				.alternatives(selection == null ? null : selection.alternatives())
				.build();
	}

	@Override
	public List<ComicDto> getComics(Long bookId) {
		if (!bookRepository.existsById(bookId)) {
			throw new ResourceNotFoundException("Book " + bookId + " not found");
		}
		var comics = comicRepository.findAllByBookIdOrderByCreatedAtDesc(bookId);
		var backgrounds = backgroundRepository.findAllByComicIdInOrderByIdAsc(comics.stream().map(Comic::getId)
				.toList()).stream().collect(Collectors.groupingBy(ComicBackground::getComicId));
		return comics.stream()
				.map(comic -> toDto(comic, backgrounds.getOrDefault(comic.getId(), List.of()), null, null))
				.toList();
	}

	@Override
	public ComicDto getComic(Long comicId) {
		var comic = requireComic(comicId);
		return toDto(comic, backgrounds(comicId), locationRepository.findAllByComicIdOrderByLocationIndex(comicId),
				panelDtos(comicId));
	}

	@Override
	@Transactional
	public void delete(Long comicId) {
		var comic = requireComic(comicId);
		archivedBookGuard.requireNotArchived(comic.getBookId());
		comicRepository.delete(comic);
		eventPublisher.publishEvent(new ComicDeletedEvent(comic.getBookId(), comicId));
		log.info("Comic deleted: comicId={}, bookId={}", comicId, comic.getBookId());
	}

	@Override
	public ComicPanelImageDto regeneratePanel(Long panelId, String prompt) {
		var panel = panelRepository.findById(panelId)
				.orElseThrow(() -> new ResourceNotFoundException("Panel " + panelId + " not found"));
		var comic = requireComic(panel.getComicId());
		requireAccepting(comic.getBookId());
		if (!FINISHED_STATUSES.contains(comic.getStatus())) {
			throw new ConflictException("Comic " + comic.getId() + " is " + comic.getStatus()
										+ "; regenerate panels once it has finished");
		}
		var change = prompt == null || prompt.isBlank() ? null : prompt.strip();
		var image = reserveImage(panel, comic, change);
		var imageId = image.getId();
		CompletableFuture.runAsync(() -> regenerate(imageId), imageExecutor);
		log.info("Panel image queued: imageId={}, panelId={}, comicId={}, version={}", imageId, panelId,
				comic.getId(), image.getVersion());
		return toImageDto(image);
	}

	@Override
	@Transactional
	public ComicPanelImageDto saveBubbles(Long imageId, List<BubbleDto> bubbles) {
		var image = requireLetterable(imageId);
		if (!hasBubbleArea(image)) {
			throw new InvalidRequestException("Panel image " + imageId + " has no bubble area; save captions instead");
		}
		requireLineIndexes(image, bubbles.stream().map(BubbleDto::getLineIndex).toList());
		var items = bubbles.stream()
				.map(bubble -> new LetteringItem(bubble.getLineIndex(), bubble.getText().strip(), bubble.getX(),
						bubble.getY(), bubble.getWidth(), bubble.getHeight(), bubble.getTailX(), bubble.getTailY(),
						bubble.getSeed()))
				.sorted(Comparator.comparingInt(LetteringItem::lineIndex))
				.toList();
		return saveLettering(image, items);
	}

	@Override
	@Transactional
	public ComicPanelImageDto saveCaptions(Long imageId, List<CaptionDto> captions) {
		var image = requireLetterable(imageId);
		if (hasBubbleArea(image)) {
			throw new InvalidRequestException("Panel image " + imageId + " has a bubble area; save bubbles instead");
		}
		requireLineIndexes(image, captions.stream().map(CaptionDto::getLineIndex).toList());
		var items = captions.stream()
				.map(caption -> LetteringItem.caption(caption.getLineIndex(), caption.getText().strip()))
				.sorted(Comparator.comparingInt(LetteringItem::lineIndex))
				.toList();
		return saveLettering(image, items);
	}

	@Override
	@Transactional
	public void resetLettering(Long imageId) {
		var image = requireImage(imageId);
		archivedBookGuard.requireNotArchived(image.getBookId());
		if (image.getLettering() == null) {
			return;
		}
		image.setLettering(null);
		panelImageRepository.save(image);
		log.info("Panel lettering reset: imageId={}, panelId={}", imageId, image.getPanelId());
	}

	@Override
	public ComicDto redraw(Long comicId, String imageModel) {
		var source = requireComic(comicId);
		requireAccepting(source.getBookId());
		if (!FINISHED_STATUSES.contains(source.getStatus())) {
			throw new ConflictException("Comic " + comicId + " is " + source.getStatus()
										+ "; redraw it once it has finished");
		}
		var panels = panelRepository.findAllByComicIdOrderByPanelIndex(comicId);
		if (panels.isEmpty() || source.getSceneId() == null) {
			throw new ConflictException("Comic " + comicId + " has no script or scene to redraw");
		}
		var model = isBlank(imageModel) ? comicProperties.image().model() : imageModel.strip();
		if (comicProperties.image().find(model).isEmpty()) {
			throw new InvalidRequestException("Image model " + model + " is not configured; use one of "
											  + comicProperties.image().models().stream()
													  .map(ComicProperties.ImageModel::name).toList());
		}
		var copy = comicRepository.save(Comic.builder()
				.bookId(source.getBookId())
				.sceneId(source.getSceneId())
				.userPrompt(source.getUserPrompt())
				.requestedPanelCount(source.getRequestedPanelCount())
				.selectionReason(source.getSelectionReason())
				.scriptModel(source.getScriptModel())
				.imageModel(model)
				.sourceComicId(comicId)
				.status(ComicStatus.PENDING)
				.build());
		try {
			copyScript(comicId, copy, panels);
		} catch (RuntimeException e) {
			markComicFailed(copy.getId(), e);
			throw e;
		}
		var copyId = copy.getId();
		CompletableFuture.runAsync(() -> runRedraw(copyId), comicExecutor);
		log.info("Comic redraw queued: comicId={}, sourceComicId={}, imageModel={}, panels={}", copyId, comicId,
				model, panels.size());
		return toDto(copy, List.of(), null, null);
	}

	/**
	 * Copies the locations, the panels, their characters and dialog, and the characters' looks of the source comic to
	 * the copy. Only the script is copied: portraits are attached, plates planned and images drawn again.
	 */
	private void copyScript(Long sourceId, Comic copy, List<ComicPanel> panels) {
		locationRepository.saveAll(locationRepository.findAllByComicIdOrderByLocationIndex(sourceId).stream()
				.map(location -> ComicLocation.builder()
						.comicId(copy.getId())
						.locationIndex(location.getLocationIndex())
						.name(location.getName())
						.description(location.getDescription())
						.roomLayout(location.getRoomLayout())
						.build())
				.toList());
		var figures = panelCharacterRepository.findAllByPanelIdInOrderByPanelIdAscLabelAsc(panels.stream()
				.map(ComicPanel::getId).toList()).stream().collect(Collectors.groupingBy(
				ComicPanelCharacter::getPanelId));
		var lines = lineRepository.findAllByPanelIdInOrderByPanelIdAscLineIndexAsc(panels.stream()
				.map(ComicPanel::getId).toList()).stream().collect(Collectors.groupingBy(ComicPanelLine::getPanelId));
		for (var panel : panels) {
			var panelCopy = panelRepository.save(ComicPanel.builder()
					.comicId(copy.getId())
					.panelIndex(panel.getPanelIndex())
					.shot(panel.getShot())
					.aspect(panel.getAspect())
					.composition(panel.getComposition())
					.extras(panel.getExtras())
					.sourceQuote(panel.getSourceQuote())
					.sourceStart(panel.getSourceStart())
					.sourceEnd(panel.getSourceEnd())
					.locationIndex(panel.getLocationIndex())
					.cameraFacing(panel.getCameraFacing())
					.narration(panel.getNarration())
					.build());
			panelCharacterRepository.saveAll(figures.getOrDefault(panel.getId(), List.of()).stream()
					.map(figure -> ComicPanelCharacter.builder()
							.panelId(panelCopy.getId())
							.label(figure.getLabel())
							.name(figure.getName())
							.characterId(figure.getCharacterId())
							.pose(figure.getPose())
							.description(figure.getDescription())
							.build())
					.toList());
			lineRepository.saveAll(lines.getOrDefault(panel.getId(), List.of()).stream()
					.map(line -> ComicPanelLine.builder()
							.panelId(panelCopy.getId())
							.lineIndex(line.getLineIndex())
							.speakerCharacterId(line.getSpeakerCharacterId())
							.speakerName(line.getSpeakerName())
							.text(line.getText())
							.startOffset(line.getStartOffset())
							.endOffset(line.getEndOffset())
							.delivery(line.getDelivery())
							.build())
					.toList());
		}
		lookRepository.saveAll(lookRepository.findAllByComicId(sourceId).stream()
				.map(look -> ComicCharacterLook.builder()
						.comicId(copy.getId())
						.bookId(copy.getBookId())
						.characterId(look.getCharacterId())
						.outfit(look.getOutfit())
						.features(look.getFeatures())
						.props(look.getProps())
						.differsFromReference(look.isDiffersFromReference())
						.bodyDiffers(look.isBodyDiffers())
						.build())
				.toList());
	}

	@Override
	public ComicImage getBackground(Long comicId) {
		requireComic(comicId);
		var background = mainBackground(backgrounds(comicId))
				.orElseThrow(() -> new ResourceNotFoundException("Comic " + comicId + " has no background image"));
		return new ComicImage(imageStorage.read(background.getBookId(), background.getFileName()),
				background.getMimeType());
	}

	@Override
	public ComicImage getBackgroundImage(Long backgroundId) {
		var background = backgroundRepository.findById(backgroundId)
				.filter(found -> found.getStatus() == ImageStatus.READY)
				.orElseThrow(() -> new ResourceNotFoundException("Background " + backgroundId + " has no image"));
		return new ComicImage(imageStorage.read(background.getBookId(), background.getFileName()),
				background.getMimeType());
	}

	@Override
	public ComicImage getPanelImage(Long imageId) {
		var image = panelImageRepository.findById(imageId)
				.filter(found -> found.getStatus() == ImageStatus.READY)
				.orElseThrow(() -> new ResourceNotFoundException("Panel image " + imageId + " has no image"));
		return new ComicImage(imageStorage.read(image.getBookId(), image.getFileName()), image.getMimeType());
	}

	private Selection select(Long bookId, String prompt) {
		var options = sceneLoader.sceneOptions(bookId);
		if (options.isEmpty()) {
			throw new NoMatchingSceneException("Book " + bookId + " has no scenes");
		}
		var response = selectionClient.select(prompt, options);
		var result = response.result();
		var byIndex = options.stream().collect(Collectors.toMap(SceneOption::sceneIndex, Function.identity()));
		if (!result.matched() || !byIndex.containsKey(result.sceneIndex())) {
			bookRepository.addPortraitUsage(bookId, response.usage().inputTokens(), response.usage().outputTokens(),
					costCalculator.cost(response.usage()), BigDecimal.ZERO);
			log.info("No scene matches comic prompt: bookId={}, matched={}, sceneIndex={}", bookId, result.matched(),
					result.sceneIndex());
			throw new NoMatchingSceneException("No scene matches the prompt"
											   + (isBlank(result.reason()) ? "" : ": " + result.reason()));
		}
		var chosenOption = byIndex.get(result.sceneIndex());
		var scene = sceneLoader.load(chosenOption.sceneId());
		var chosen = choice(chosenOption, result.reason());
		var alternatives = Optional.ofNullable(result.alternatives()).orElse(List.of()).stream()
				.filter(alternative -> alternative.sceneIndex() != result.sceneIndex())
				.filter(alternative -> byIndex.containsKey(alternative.sceneIndex()))
				.collect(Collectors.toMap(SceneSelection.Alternative::sceneIndex, Function.identity(),
						(first, second) -> first, LinkedHashMap::new))
				.values().stream()
				.limit(MAX_ALTERNATIVES)
				.map(alternative -> choice(byIndex.get(alternative.sceneIndex()), alternative.reason()))
				.toList();
		log.info("Comic scene selected: bookId={}, sceneIndex={}, alternatives={}", bookId, result.sceneIndex(),
				alternatives.size());
		return new Selection(scene, result.reason(), chosen, alternatives, response.usage());
	}

	private static SceneChoiceDto choice(SceneOption option, String reason) {
		return SceneChoiceDto.builder()
				.sceneId(option.sceneId())
				.sceneIndex(option.sceneIndex())
				.summary(option.summary())
				.reason(reason)
				.build();
	}

	/**
	 * The whole job of one comic; marks the comic FAILED on any error before the panels.
	 */
	private void runComic(Long comicId) {
		try {
			var comic = requireComic(comicId);
			comic.setStatus(ComicStatus.SCRIPTING);
			comic = comicRepository.save(comic);
			var scene = sceneLoader.load(comic.getSceneId());
			var sceneText = contentRepository.findExcerpt(comic.getBookId(), scene.startOffset(),
					scene.endOffset() - scene.startOffset());
			var bookLooks = new HashMap<Long, Optional<String>>();
			var script = writeScript(comic, scene, sceneText, bookLooks);
			saveLocations(comic, scene, script);
			var panels = savePanels(comic, scene, sceneText, script);
			var looks = saveLooks(comic, scene, script);
			comic = requireComic(comicId);
			comic.setScriptModel(scriptClient.model());
			comicRepository.save(comic);
			drawComic(comicId, scene, panels, looks, bookLooks);
		} catch (Exception e) {
			log.error("Comic generation failed: comicId={}", comicId, e);
			markComicFailed(comicId, e);
		}
	}

	/**
	 * The job of a redrawn comic: draws the copied script.
	 */
	private void runRedraw(Long comicId) {
		try {
			var comic = requireComic(comicId);
			var scene = sceneLoader.load(comic.getSceneId());
			var panels = panelRepository.findAllByComicIdOrderByPanelIndex(comicId);
			var figures = panelCharacterRepository.findAllByPanelIdInOrderByPanelIdAscLabelAsc(panels.stream()
					.map(ComicPanel::getId).toList()).stream().collect(Collectors.groupingBy(
					ComicPanelCharacter::getPanelId));
			var saved = panels.stream()
					.map(panel -> new SavedPanel(panel, figures.getOrDefault(panel.getId(), List.of())))
					.toList();
			drawComic(comicId, scene, saved, lookRepository.findAllByComicId(comicId), new HashMap<>());
		} catch (Exception e) {
			log.error("Comic redraw failed: comicId={}", comicId, e);
			markComicFailed(comicId, e);
		}
	}

	/**
	 * Draws a scripted comic: requests the portraits, plans and draws the background plates while waiting for them,
	 * then the scene looks, then the panels, and finishes the comic. Throws on a failure before the panels.
	 *
	 * @param bookLooks the book's looks of characters by id, reused and filled in
	 */
	private void drawComic(Long comicId, ComicScene scene, List<SavedPanel> panels, List<ComicCharacterLook> looks,
						   Map<Long, Optional<String>> bookLooks) {
		var portraits = requestPortraits(panels, scene.startOffset());
		var comic = requireComic(comicId);
		comic.setStatus(ComicStatus.DRAWING_BACKGROUND);
		var style = styleRepository.findFirstByOrderByIdAsc()
					.orElseThrow(() -> new IllegalStateException("No image style is configured"));
		comic.setStyleId(style.getId());
		var drawing = comicRepository.save(comic);
		var scripted = panels.stream().map(SavedPanel::panel).toList();
		var plan = BackgroundPlanner.plan(views(scripted), comicProperties.maxBackgrounds());
		var backgrounds = drawBackgrounds(drawing, scene, style, saveBackgrounds(drawing, scripted, plan));

		var readyPortraits = attachPortraits(panels, portraits, scene, bookLooks);
		var lookJobs = drawLooks(drawing, looks, readyPortraits, style);
		backgrounds.join();
		CompletableFuture.allOf(lookJobs.toArray(CompletableFuture[]::new)).join();
		comic = requireComic(comicId);
		comic.setStatus(ComicStatus.DRAWING_PANELS);
		comic = comicRepository.save(comic);
		var finalComic = comic;
		var imageIds = new LinkedHashMap<Integer, Long>();
		scripted.forEach(panel -> imageIds.put(panel.getPanelIndex(), reserveImage(panel, finalComic, null).getId()));
		drawPanels(imageIds, plan.anchorByPanel());
		finishComic(comicId, List.copyOf(imageIds.values()));
	}

	/**
	 * Draws the anchor panels in parallel, then the others, so they can use their anchor as a reference for the room
	 * and the people.
	 *
	 * @param imageIds      the image to draw by panel index
	 * @param anchorByPanel the anchor's panel index by panel index; absent for a panel without one
	 */
	private void drawPanels(Map<Integer, Long> imageIds, Map<Integer, Integer> anchorByPanel) {
		for (var anchored : List.of(false, true)) {
			CompletableFuture.allOf(imageIds.entrySet().stream()
					.filter(entry -> anchorByPanel.containsKey(entry.getKey()) == anchored)
					.map(entry -> CompletableFuture.runAsync(() -> drawPanel(entry.getValue()), imageExecutor))
					.toArray(CompletableFuture[]::new)).join();
		}
	}

	private static List<BackgroundPlanner.PanelView> views(List<ComicPanel> panels) {
		return panels.stream()
				.map(panel -> new BackgroundPlanner.PanelView(panel.getPanelIndex(), panel.getLocationIndex(),
						panel.getCameraFacing(), panel.getShot()))
				.toList();
	}

	/**
	 * Saves the plates of the plan, PENDING, and sets each panel's plate.
	 */
	private List<ComicBackground> saveBackgrounds(Comic comic, List<ComicPanel> panels, BackgroundPlanner.Plan plan) {
		var saved = new ArrayList<ComicBackground>();
		for (var plate : plan.plates()) {
			saved.add(backgroundRepository.save(ComicBackground.builder()
					.comicId(comic.getId())
					.bookId(comic.getBookId())
					.locationIndex(plate.locationIndex())
					.facing(plate.facing())
					.sourceBackgroundId(plate.primaryPlate() == null ? null
							: saved.get(plate.primaryPlate()).getId())
					.status(ImageStatus.PENDING)
					.build()));
		}
		for (var panel : panels) {
			var plate = plan.plateByPanel().get(panel.getPanelIndex());
			panel.setBackgroundId(plate == null ? null : saved.get(plate).getId());
		}
		panelRepository.saveAll(panels);
		log.info("Comic backgrounds planned: comicId={}, plates={}, panelsWithoutPlate={}", comic.getId(),
				saved.size(), panels.size() - plan.plateByPanel().size());
		return saved;
	}

	/**
	 * Starts drawing the plates: the primary ones in parallel, each secondary one after its primary.
	 *
	 * @return the running jobs together; they never complete exceptionally
	 */
	private CompletableFuture<Void> drawBackgrounds(Comic comic, ComicScene scene, ImageStyle style,
													List<ComicBackground> backgrounds) {
		var model = imageModel(comic);
		var locations = locationRepository.findAllByComicIdOrderByLocationIndex(comic.getId()).stream()
				.collect(Collectors.toMap(ComicLocation::getLocationIndex, Function.identity()));
		var primaries = new HashMap<Long, CompletableFuture<Void>>();
		var jobs = new ArrayList<CompletableFuture<Void>>();
		for (var background : backgrounds) {
			if (background.getSourceBackgroundId() == null) {
				var job = CompletableFuture.runAsync(() -> drawBackground(background.getId(), scene, style, model,
						locations), imageExecutor);
				primaries.put(background.getId(), job);
				jobs.add(job);
			}
		}
		for (var background : backgrounds) {
			if (background.getSourceBackgroundId() != null) {
				jobs.add(primaries.get(background.getSourceBackgroundId()).thenRunAsync(() -> drawBackground(
						background.getId(), scene, style, model, locations), imageExecutor));
			}
		}
		return CompletableFuture.allOf(jobs.toArray(CompletableFuture[]::new));
	}

	/**
	 * Writes the script and has the {@link ScriptReviewLoop} check and repair its dialog.
	 *
	 * @param bookLooks the book's looks of characters by id, filled for the cast and reused for the panels
	 */
	private ComicScript writeScript(Comic comic, ComicScene scene, String sceneText,
									Map<Long, Optional<String>> bookLooks) {
		var contextChars = comicProperties.contextChars();
		var beforeStart = Math.max(0, scene.startOffset() - contextChars);
		var before = contentRepository.findExcerpt(comic.getBookId(), beforeStart, scene.startOffset() - beforeStart);
		var after = contentRepository.findExcerpt(comic.getBookId(), scene.endOffset(), contextChars);
		var castIds = scene.cast().stream().map(Member::characterId).collect(Collectors.toSet());
		var input = new ComicScriptInput(nullToEmpty(before), sceneText, nullToEmpty(after), scene.location(),
				scene.locationDescription(), scene.timeOfDay(), scene.setting(),
				scene.cast().stream().map(member -> new CastMember(member.name(), member.aliases(), member.sex(),
						member.speaks(), bookLooks.computeIfAbsent(member.characterId(),
						characterId -> bookLooks(characterId, scene)).orElse(null))).toList(),
				scene.characters().stream().filter(member -> !castIds.contains(member.characterId()))
						.map(member -> new RosterEntry(member.name(), member.aliases())).toList(),
				comic.getUserPrompt(), comic.getRequestedPanelCount());
		var response = scriptClient.write(input);
		recordUsage(comic, response.usage(), costCalculator.cost(response.usage(), comicProperties.scriptPricing()),
				BigDecimal.ZERO);
		log.info("Comic script written: comicId={}, sceneId={}, panels={}", comic.getId(), scene.sceneId(),
				response.result().panels().size());
		return scriptReviewLoop.improve(new ScriptReviewLoop.Request(comic.getId(), comic.getBookId(), input,
				response.result()));
	}

	/**
	 * Saves the script. Names are matched in the scene's cast first, then in the whole book; quotes are located in
	 * the scene text, and a line found exactly keeps the book's wording.
	 */
	private List<SavedPanel> savePanels(Comic comic, ComicScene scene, String sceneText, ComicScript script) {
		var castIndex = nameIndex(scene.cast());
		var bookIndex = nameIndex(scene.characters());
		Function<String, Optional<Member>> resolve = name -> castIndex.find(name).or(() -> bookIndex.find(name));
		var names = names(scene);
		var scriptLooks = scriptLooks(script, resolve, names);
		var saved = new ArrayList<SavedPanel>();
		for (var i = 0; i < script.panels().size(); i++) {
			var scripted = script.panels().get(i);
			var source = locate(sceneText, scene.startOffset(), scripted.sourceQuote(), comic.getId(), i);
			var narration = locate(sceneText, scene.startOffset(), scripted.narration(), comic.getId(), i);
			var panel = panelRepository.save(ComicPanel.builder()
					.comicId(comic.getId())
					.panelIndex(i)
					.shot(scripted.shot() == null ? PanelShot.MEDIUM : scripted.shot())
					.aspect(scripted.aspect() == null ? PanelAspect.SQUARE : scripted.aspect())
					.composition(ComicPrompts.withoutNames(nullToEmpty(scripted.composition()), names))
					.extras(isBlank(scripted.extras()) ? null : ComicPrompts.withoutNames(scripted.extras().strip(),
							names))
					.sourceQuote(source.text())
					.sourceStart(source.start())
					.sourceEnd(source.end())
					.locationIndex(scripted.location() == null ? 0 : scripted.location())
					.cameraFacing(scripted.cameraFacing())
					.narration(blankToNull(narration.text()))
					.build());
			var figures = figures(panel, scripted.characters(), resolve, names, scriptLooks, comic.getId());
			panelCharacterRepository.saveAll(figures);
			lineRepository.saveAll(lines(panel, scripted.dialog(), resolve, sceneText, scene.startOffset(),
					comic.getId()));
			saved.add(new SavedPanel(panel, figures));
		}
		return saved;
	}

	/**
	 * Saves the script's look of each cast member it names in this scene, once per character. A name that matches no
	 * character is logged and dropped: such a person is drawn from the panel's looks instead.
	 */
	private List<ComicCharacterLook> saveLooks(Comic comic, ComicScene scene, ComicScript script) {
		var castIndex = nameIndex(scene.cast());
		var bookIndex = nameIndex(scene.characters());
		var names = names(scene);
		var looks = new LinkedHashMap<Long, ComicCharacterLook>();
		for (var cast : Optional.ofNullable(script.cast()).orElse(List.of())) {
			var name = nullToEmpty(cast.name());
			var match = castIndex.find(name).or(() -> bookIndex.find(name));
			if (match.isEmpty()) {
				log.warn("Comic look not resolved: comicId={}, name={}", comic.getId(), name);
				continue;
			}
			looks.putIfAbsent(match.get().characterId(), ComicCharacterLook.builder()
					.comicId(comic.getId())
					.bookId(comic.getBookId())
					.characterId(match.get().characterId())
					.outfit(blankToNull(ComicPrompts.withoutNames(cast.outfit(), names)))
					.features(blankToNull(ComicPrompts.withoutNames(cast.features(), names)))
					.props(blankToNull(ComicPrompts.withoutNames(cast.props(), names)))
					.differsFromReference(cast.differsFromReference())
					.bodyDiffers(cast.bodyDiffers())
					.build());
		}
		var saved = lookRepository.saveAll(looks.values());
		log.info("Comic looks saved: comicId={}, looks={}, differing={}", comic.getId(), saved.size(),
				saved.stream().filter(ComicCharacterLook::isDiffersFromReference).count());
		return saved;
	}

	/**
	 * Saves the script's locations in their order, without names of people.
	 */
	private void saveLocations(Comic comic, ComicScene scene, ComicScript script) {
		var names = names(scene);
		var locations = new ArrayList<ComicLocation>();
		for (var i = 0; i < script.locations().size(); i++) {
			var location = script.locations().get(i);
			locations.add(ComicLocation.builder()
					.comicId(comic.getId())
					.locationIndex(i)
					.name(blankToNull(ComicPrompts.withoutNames(location.name(), names)))
					.description(ComicPrompts.withoutNames(location.description().strip(), names))
					.roomLayout(roomLayout(location.roomLayout(), names))
					.build());
		}
		locationRepository.saveAll(locations);
		log.info("Comic locations saved: comicId={}, locations={}", comic.getId(), locations.size());
	}

	/**
	 * A room layout as one line, e.g. "window: left wall; fireplace: right wall"; null when empty.
	 */
	private static String roomLayout(List<String> layout, Collection<String> names) {
		var items = Optional.ofNullable(layout).orElse(List.of()).stream()
				.filter(item -> !isBlank(item))
				.map(item -> ComicPrompts.withoutNames(item.strip(), names))
				.toList();
		return items.isEmpty() ? null : String.join("; ", items);
	}

	/**
	 * The script's looks of each person missing from the catalogue, by lower-cased name: the first given in any
	 * panel, so every panel describes the person the same way.
	 */
	private static Map<String, String> scriptLooks(ComicScript script, Function<String, Optional<Member>> resolve,
												   Collection<String> names) {
		var looks = new HashMap<String, String>();
		script.panels().stream()
				.flatMap(panel -> Optional.ofNullable(panel.characters()).orElse(List.of()).stream())
				.filter(figure -> !isBlank(figure.looks()) && resolve.apply(nullToEmpty(figure.name())).isEmpty())
				.forEach(figure -> looks.putIfAbsent(lookKey(figure.name()),
						ComicPrompts.withoutNames(figure.looks().strip(), names)));
		return looks;
	}

	private static String lookKey(String name) {
		return nullToEmpty(name).toLowerCase(Locale.ROOT);
	}

	private List<ComicPanelCharacter> figures(ComicPanel panel, List<ComicScript.Figure> scripted,
											  Function<String, Optional<Member>> resolve, Collection<String> names,
											  Map<String, String> scriptLooks, Long comicId) {
		var figures = new ArrayList<ComicPanelCharacter>();
		var list = Optional.ofNullable(scripted).orElse(List.of());
		for (var i = 0; i < list.size() && i < LABELS.length(); i++) {
			var figure = list.get(i);
			var name = nullToEmpty(figure.name());
			var match = resolve.apply(name);
			if (match.isEmpty()) {
				log.warn("Comic character not resolved: comicId={}, panel={}, name={}", comicId,
						panel.getPanelIndex(), name);
			}
			figures.add(ComicPanelCharacter.builder()
					.panelId(panel.getId())
					.label(String.valueOf(LABELS.charAt(i)))
					.name(name)
					.characterId(match.map(Member::characterId).orElse(null))
					.pose(ComicPrompts.withoutNames(nullToEmpty(figure.pose()), names))
					.description(match.isEmpty() ? scriptLooks.get(lookKey(name)) : null)
					.build());
		}
		return figures;
	}

	private List<ComicPanelLine> lines(ComicPanel panel, List<ComicScript.Line> dialog,
									   Function<String, Optional<Member>> resolve, String sceneText, int sceneStart,
									   Long comicId) {
		var lines = new ArrayList<ComicPanelLine>();
		var list = Optional.ofNullable(dialog).orElse(List.of());
		for (var i = 0; i < list.size(); i++) {
			var line = list.get(i);
			if (isBlank(line.quote())) {
				continue;
			}
			var located = locate(sceneText, sceneStart, line.quote(), comicId, panel.getPanelIndex());
			lines.add(ComicPanelLine.builder()
					.panelId(panel.getId())
					.lineIndex(lines.size())
					.speakerCharacterId(resolve.apply(line.speaker()).map(Member::characterId).orElse(null))
					.speakerName(isBlank(line.speaker()) ? null : line.speaker().strip())
					.text(located.text())
					.startOffset(located.start())
					.endOffset(located.end())
					.delivery(blankToNull(line.delivery()))
					.build());
		}
		return lines;
	}

	/**
	 * An exact or tolerant match takes the text from the book; an approximate match keeps the model's quote with the
	 * span it came from; an unknown quote keeps no offsets.
	 */
	private LocatedText locate(String sceneText, int sceneStart, String quote, Long comicId, int panelIndex) {
		if (isBlank(quote)) {
			return new LocatedText(null, null, null);
		}
		var exact = quoteLocator.locate(sceneText, 0, sceneText.length(), quote);
		if (exact.isPresent()) {
			var span = exact.get();
			return new LocatedText(sceneText.substring(span.start(), span.end()), sceneStart + span.start(),
					sceneStart + span.end());
		}
		var approximate = quoteLocator.locateApproximately(sceneText, 0, sceneText.length(), quote);
		if (approximate.isPresent()) {
			log.info("Quote matched approximately: comicId={}, panel={}, quote={}", comicId, panelIndex, quote);
			return new LocatedText(quote.strip(), sceneStart + approximate.get().start(),
					sceneStart + approximate.get().end());
		}
		log.warn("Comic quote not found in scene: comicId={}, panel={}, quote={}", comicId, panelIndex, quote);
		return new LocatedText(quote.strip(), null, null);
	}

	/**
	 * Starts the portraits of every matched character at once; a character whose portrait cannot be requested is
	 * drawn without a reference.
	 */
	private Map<Long, CompletableFuture<PortraitDto>> requestPortraits(List<SavedPanel> panels, int offset) {
		var portraits = new LinkedHashMap<Long, CompletableFuture<PortraitDto>>();
		panels.stream()
				.flatMap(panel -> panel.figures().stream())
				.map(ComicPanelCharacter::getCharacterId)
				.filter(Objects::nonNull)
				.distinct()
				.forEach(characterId -> portraits.put(characterId, ensurePortrait(characterId, offset)));
		return portraits;
	}

	private CompletableFuture<PortraitDto> ensurePortrait(Long characterId, int offset) {
		try {
			return portraitService.ensurePortrait(characterId, offset);
		} catch (RuntimeException e) {
			return CompletableFuture.failedFuture(e);
		}
	}

	/**
	 * Sets the READY portraits on the panels' characters. A matched character without one gets the book's
	 * appearance, clothing and role at the scene's start as text instead, the same for every panel.
	 *
	 * @param bookLooks the book's looks of characters by id, reused and filled in
	 * @return the READY portrait id by character id
	 */
	private Map<Long, Long> attachPortraits(List<SavedPanel> panels,
											Map<Long, CompletableFuture<PortraitDto>> portraits, ComicScene scene,
											Map<Long, Optional<String>> bookLooks) {
		var ready = new HashMap<Long, Long>();
		portraits.forEach((characterId, future) -> {
			try {
				var portrait = future.get(PORTRAIT_WAIT.toMillis(), TimeUnit.MILLISECONDS);
				if (portrait.getStatus() == PortraitStatus.READY) {
					ready.put(characterId, portrait.getId());
				} else {
					log.warn("Portrait for comic not ready: characterId={}, portraitId={}, status={}", characterId,
							portrait.getId(), portrait.getStatus());
				}
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				throw new IllegalStateException("Interrupted while waiting for portraits", e);
			} catch (Exception e) {
				log.warn("Portrait for comic failed: characterId={}", characterId, e);
			}
		});
		var matched = panels.stream()
				.flatMap(panel -> panel.figures().stream())
				.filter(figure -> figure.getCharacterId() != null)
				.toList();
		for (var figure : matched) {
			var portraitId = ready.get(figure.getCharacterId());
			figure.setPortraitId(portraitId);
			if (portraitId == null) {
				figure.setDescription(bookLooks.computeIfAbsent(figure.getCharacterId(),
						characterId -> bookLooks(characterId, scene)).orElse(null));
			}
		}
		panelCharacterRepository.saveAll(matched);
		return ready;
	}

	/**
	 * Starts drawing the scene look of every character whose look differs from their READY portrait. A character
	 * without a portrait keeps the look as text.
	 *
	 * @param readyPortraits READY portrait id by character id
	 * @return the running jobs; they never complete exceptionally
	 */
	private List<CompletableFuture<Void>> drawLooks(Comic comic, List<ComicCharacterLook> looks,
													Map<Long, Long> readyPortraits, ImageStyle style) {
		var model = imageModel(comic);
		var jobs = new ArrayList<CompletableFuture<Void>>();
		for (var look : looks) {
			var portraitId = readyPortraits.get(look.getCharacterId());
			if (!look.isDiffersFromReference() || portraitId == null || sceneLook(look) == null) {
				continue;
			}
			look.setSourcePortraitId(portraitId);
			look.setStatus(ImageStatus.PENDING);
			var lookId = lookRepository.save(look).getId();
			jobs.add(CompletableFuture.runAsync(() -> drawLook(lookId, style, model), imageExecutor));
		}
		log.info("Comic looks queued: comicId={}, images={}", comic.getId(), jobs.size());
		return jobs;
	}

	/**
	 * Draws one scene look: an edit of the portrait into the scene's clothes and props, or, when the scene changes the
	 * character's body, a new reference from text. A failure leaves the panels with the portrait and the look as text.
	 */
	private void drawLook(Long lookId, ImageStyle style, ComicProperties.ImageModel model) {
		try {
			var look = lookRepository.findById(lookId)
					.orElseThrow(() -> new IllegalStateException("Comic look " + lookId + " not found"));
			look.setStatus(ImageStatus.GENERATING);
			look = lookRepository.save(look);
			var text = sceneLook(look).text();
			GeneratedImage image;
			if (look.isBodyDiffers()) {
				image = imageClient.generateWith(model.name(), ComicPrompts.lookFromText(style.getPrompt(), text));
			} else {
				var portrait = portraitRepository.findById(look.getSourcePortraitId())
						.orElseThrow(() -> new IllegalStateException("Portrait of comic look " + lookId
																	  + " not found"));
				var source = new SourceImage(imageStorage.read(portrait.getBookId(), portrait.getFileName()),
						portrait.getMimeType());
				image = imageClient.editWith(model.name(), ComicPrompts.costume(style.getPrompt(), text), source);
			}
			var baseName = "comic_" + look.getComicId() + "_look_" + look.getCharacterId();
			var fileName = imageStorage.store(look.getBookId(), baseName, image.bytes(), image.mimeType());
			var cost = model.pricing().cost(image.inputTokens(), image.outputTokens());
			look.setStatus(ImageStatus.READY);
			look.setFileName(fileName);
			look.setMimeType(image.mimeType());
			look.setModel(model.name());
			look.setInputTokens(image.inputTokens());
			look.setOutputTokens(image.outputTokens());
			look.setCostUsd(cost);
			try {
				lookRepository.save(look);
			} catch (RuntimeException e) {
				deleteOrphan(look.getBookId(), fileName);
				throw e;
			}
			comicRepository.addUsage(look.getComicId(), 0, 0, BigDecimal.ZERO, cost);
			bookRepository.addPortraitUsage(look.getBookId(), 0, 0, BigDecimal.ZERO, cost);
			log.info("Comic look ready: lookId={}, comicId={}, characterId={}, from={}, file={}, costUsd={}", lookId,
					look.getComicId(), look.getCharacterId(), look.isBodyDiffers() ? "text" : "portrait", fileName,
					cost);
		} catch (Exception e) {
			log.warn("Comic look failed; its panels use the portrait and the look as text: lookId={}", lookId, e);
			markLookFailed(lookId, e);
		}
	}

	private void markLookFailed(Long lookId, Exception cause) {
		try {
			lookRepository.findById(lookId).ifPresent(look -> {
				look.setStatus(ImageStatus.FAILED);
				look.setErrorMessage(truncate(messageOf(cause)));
				lookRepository.save(look);
			});
		} catch (RuntimeException e) {
			log.error("Could not record comic look failure: lookId={}", lookId, e);
		}
	}

	private static SceneLook sceneLook(ComicCharacterLook look) {
		return SceneLook.of(look.getOutfit(), look.getFeatures(), look.getProps());
	}

	/**
	 * The character's appearance, clothing and role at the scene's start, as the book states them, e.g.
	 * "female; auburn hair; grey wool coat; governess".
	 */
	private Optional<String> bookLooks(Long characterId, ComicScene scene) {
		try {
			var subject = subjectLoader.load(characterId);
			var state = CharacterStates.stateAt(subject.observations(), subject.scenes(), scene.startOffset());
			var parts = new ArrayList<String>();
			if (subject.sex() != CharacterSex.UNDEFINED) {
				parts.add(subject.sex().name().toLowerCase(Locale.ROOT));
			}
			for (var kind : List.of(ObservationKind.APPEARANCE, ObservationKind.CLOTHING, ObservationKind.ROLE)) {
				state.stream()
						.filter(observation -> observation.getKind() == kind)
						.map(CharacterObservation::getDescription)
						.filter(description -> !isBlank(description))
						.map(String::strip)
						.forEach(parts::add);
			}
			log.info("Comic character drawn from text: characterId={}, sceneId={}, traits={}", characterId,
					scene.sceneId(), parts.size());
			return parts.isEmpty() ? Optional.empty()
					: Optional.of(ComicPrompts.withoutNames(String.join("; ", parts), names(scene)));
		} catch (RuntimeException e) {
			log.warn("Could not describe comic character without portrait: characterId={}", characterId, e);
			return Optional.empty();
		}
	}

	/**
	 * Draws one plate: a primary one from text, a secondary one from its READY primary plate, or from text when the
	 * primary failed. A failure leaves the plate's panels without it.
	 *
	 * @param locations the comic's locations by index
	 */
	private void drawBackground(Long backgroundId, ComicScene scene, ImageStyle style,
								ComicProperties.ImageModel model, Map<Integer, ComicLocation> locations) {
		try {
			var background = backgroundRepository.findById(backgroundId)
					.orElseThrow(() -> new IllegalStateException("Comic background " + backgroundId + " not found"));
			background.setStatus(ImageStatus.GENERATING);
			background = backgroundRepository.save(background);
			var location = Optional.ofNullable(locations.get(background.getLocationIndex()))
					.orElseThrow(() -> new IllegalStateException("Location of comic background " + backgroundId
																 + " not found"));
			var alsoKnownAs = location.getLocationIndex() == 0 ? scene.location() : location.getName();
			var primary = Optional.ofNullable(background.getSourceBackgroundId())
					.flatMap(backgroundRepository::findById)
					.filter(found -> found.getStatus() == ImageStatus.READY);
			var references = new ArrayList<SourceImage>();
			String prompt;
			if (primary.isPresent()) {
				references.add(new SourceImage(imageStorage.read(primary.get().getBookId(), primary.get().getFileName()),
						primary.get().getMimeType()));
				prompt = ComicPrompts.turnedBackground(style.getPrompt(), scene.setting(), alsoKnownAs,
						scene.timeOfDay(), location.getDescription(), location.getRoomLayout(),
						primary.get().getFacing(), background.getFacing());
			} else {
				prompt = ComicPrompts.background(style.getPrompt(), scene.setting(), alsoKnownAs, scene.timeOfDay(),
						location.getDescription(), location.getRoomLayout(), background.getFacing());
			}
			var baseName = "comic_" + background.getComicId() + "_bg_" + background.getLocationIndex() + "_"
						   + background.getFacing().name().toLowerCase(Locale.ROOT);
			var image = drawFullBleed(model.name(), prompt, references, PanelAspect.WIDE.ratio(), "comicId="
					+ background.getComicId() + ", background=" + backgroundId);
			var fileName = imageStorage.store(background.getBookId(), baseName, image.bytes(), image.mimeType());
			var cost = model.pricing().cost(image.inputTokens(), image.outputTokens());
			background.setStatus(ImageStatus.READY);
			background.setFileName(fileName);
			background.setMimeType(image.mimeType());
			background.setModel(model.name());
			background.setInputTokens(image.inputTokens());
			background.setOutputTokens(image.outputTokens());
			background.setCostUsd(cost);
			try {
				backgroundRepository.save(background);
			} catch (RuntimeException e) {
				deleteOrphan(background.getBookId(), fileName);
				throw e;
			}
			comicRepository.addUsage(background.getComicId(), 0, 0, BigDecimal.ZERO, cost);
			bookRepository.addPortraitUsage(background.getBookId(), 0, 0, BigDecimal.ZERO, cost);
			log.info("Comic background ready: backgroundId={}, comicId={}, location={}, facing={}, from={}, file={}, "
					 + "costUsd={}", backgroundId, background.getComicId(), background.getLocationIndex(),
					background.getFacing(), primary.isPresent() ? "primary" : "text", fileName, cost);
		} catch (Exception e) {
			log.warn("Comic background failed; its panels are drawn without it: backgroundId={}", backgroundId, e);
			markBackgroundFailed(backgroundId, e);
		}
	}

	private void markBackgroundFailed(Long backgroundId, Exception cause) {
		try {
			backgroundRepository.findById(backgroundId).ifPresent(background -> {
				background.setStatus(ImageStatus.FAILED);
				background.setErrorMessage(truncate(messageOf(cause)));
				backgroundRepository.save(background);
			});
		} catch (RuntimeException e) {
			log.error("Could not record comic background failure: backgroundId={}", backgroundId, e);
		}
	}

	/**
	 * Saves the next version of the panel's image. Synchronized so two requests never pick the same version; the
	 * unique constraint on the panel and version backs this up.
	 */
	private synchronized ComicPanelImage reserveImage(ComicPanel panel, Comic comic, String userPrompt) {
		var version = panelImageRepository.findFirstByPanelIdOrderByVersionDesc(panel.getId())
				.map(newest -> newest.getVersion() + 1).orElse(1);
		return panelImageRepository.save(ComicPanelImage.builder()
				.panelId(panel.getId())
				.comicId(comic.getId())
				.bookId(comic.getBookId())
				.version(version)
				.status(ImageStatus.PENDING)
				.userPrompt(userPrompt)
				.build());
	}

	/**
	 * A regenerated panel that succeeds makes a comic whose panels had all failed READY again.
	 */
	private void regenerate(Long imageId) {
		if (drawPanel(imageId)) {
			panelImageRepository.findById(imageId)
					.flatMap(image -> comicRepository.findById(image.getComicId()))
					.filter(comic -> comic.getStatus() == ComicStatus.FAILED)
					.ifPresent(comic -> {
						comic.setStatus(ComicStatus.READY);
						comic.setErrorMessage(null);
						comicRepository.save(comic);
					});
		}
	}

	/**
	 * @return whether the image is READY
	 */
	private boolean drawPanel(Long imageId) {
		ComicPanelImage image = null;
		try {
			image = panelImageRepository.findById(imageId)
					.orElseThrow(() -> new ResourceNotFoundException("Panel image " + imageId + " not found"));
			image.setStatus(ImageStatus.GENERATING);
			image = panelImageRepository.save(image);
			var panel = panelRepository.findById(image.getPanelId())
					.orElseThrow(() -> new IllegalStateException("Panel of image " + imageId + " not found"));
			var comic = requireComic(image.getComicId());
			var style = Optional.ofNullable(comic.getStyleId()).flatMap(styleRepository::findById)
					.or(styleRepository::findFirstByOrderByIdAsc)
					.orElseThrow(() -> new IllegalStateException("No image style is configured"));
			var references = new ArrayList<SourceImage>();
			Integer backgroundImage = null;
			CameraFacing backgroundFacing = null;
			var background = Optional.ofNullable(panel.getBackgroundId()).flatMap(backgroundRepository::findById)
					.filter(found -> found.getStatus() == ImageStatus.READY);
			if (background.isPresent()) {
				references.add(new SourceImage(imageStorage.read(background.get().getBookId(),
						background.get().getFileName()), background.get().getMimeType()));
				backgroundImage = references.size();
				backgroundFacing = background.get().getFacing();
			}
			var roomLayout = locationRepository.findAllByComicIdOrderByLocationIndex(comic.getId()).stream()
					.filter(location -> location.getLocationIndex() == panel.getLocationIndex())
					.findFirst()
					.map(ComicLocation::getRoomLayout)
					.orElse(null);
			Integer anchorImage = null;
			var anchor = anchor(panel);
			if (anchor.isPresent()) {
				references.add(new SourceImage(imageStorage.read(anchor.get().getBookId(), anchor.get().getFileName()),
						anchor.get().getMimeType()));
				anchorImage = references.size();
			}
			var looks = lookRepository.findAllByComicId(comic.getId()).stream()
					.collect(Collectors.toMap(ComicCharacterLook::getCharacterId, Function.identity()));
			var figures = new ArrayList<Figure>();
			for (var character : panelCharacterRepository.findAllByPanelIdInOrderByPanelIdAscLabelAsc(
					List.of(panel.getId()))) {
				figures.add(figure(character, character.getCharacterId() == null ? null
						: looks.get(character.getCharacterId()), references));
			}
			var input = new PanelInput(panel.getShot(), panel.getComposition(), panel.getExtras(), figures,
					backgroundImage, backgroundFacing, anchorImage, roomLayout, panel.getCameraFacing(),
					sceneSetting(comic), image.getUserPrompt());
			var prompt = ComicPrompts.panel(style.getPrompt(), input);
			var model = imageModel(comic);
			var aspectRatio = panel.getAspect().ratio();
			var target = "comicId=" + comic.getId() + ", panel=" + panel.getPanelIndex() + ", imageId=" + imageId;
			var drawn = comicProperties.review().enabled()
					? reviewLoop.draw(new PanelReviewLoop.Request(imageId, comic.getId(), comic.getBookId(),
							style.getPrompt(), input, prompt, references, model, target),
					(attemptPrompt, attemptReferences) -> drawFullBleed(model.name(), attemptPrompt,
							attemptReferences, aspectRatio, target))
					: new PanelReviewLoop.Drawn(drawFullBleed(model.name(), prompt, references, aspectRatio, target),
					null, 1);
			completeImage(image, panel, drawn, model);
			return true;
		} catch (Exception e) {
			log.error("Panel image failed: imageId={}, comicId={}", imageId, image == null ? null : image.getComicId(),
					e);
			markImageFailed(imageId, e);
			return false;
		}
	}

	/**
	 * Draws the image and removes a frame the model drew despite the prompt. A frame too big to crop costs one more
	 * image call; the second image is kept even when it is framed too. The returned tokens cover both calls.
	 *
	 * @param target identifiers of the image for the logs
	 */
	private GeneratedImage drawFullBleed(String model, String prompt, List<SourceImage> references,
										 String aspectRatio, String target) {
		var first = imageClient.generateWith(model, prompt, references, aspectRatio);
		var check = frameDetector.inspect(first);
		logFrameCheck(check, target);
		if (check.outcome() != FrameDetector.Outcome.FRAMED) {
			return check.image();
		}
		log.info("Framed image drawn again: {}, reason={}", target, check.reason());
		var retry = frameDetector.inspect(imageClient.generateWith(model, prompt, references, aspectRatio));
		logFrameCheck(retry, target);
		if (retry.outcome() == FrameDetector.Outcome.FRAMED) {
			log.warn("Image still framed after drawing it again; keeping it: {}, reason={}", target, retry.reason());
		}
		var kept = retry.image();
		return new GeneratedImage(kept.bytes(), kept.mimeType(), first.inputTokens() + kept.inputTokens(),
				first.outputTokens() + kept.outputTokens());
	}

	private static void logFrameCheck(FrameDetector.FrameCheck check, String target) {
		switch (check.outcome()) {
			case CROPPED -> log.info("Frame cropped from image: {}, reason={}", target, check.reason());
			case UNREADABLE -> log.warn("Image could not be decoded for the frame check; kept as drawn: {}", target);
			default -> {
			}
		}
	}

	/**
	 * The figure of a panel character, adding its reference image: the READY scene look, else the READY portrait
	 * with the look as text when it differs, else no image with the character's description and the look as text.
	 */
	private Figure figure(ComicPanelCharacter character, ComicCharacterLook look, List<SourceImage> references) {
		var sceneLook = look == null || !look.isDiffersFromReference() ? null : sceneLook(look);
		if (look != null && look.getStatus() == ImageStatus.READY) {
			references.add(new SourceImage(imageStorage.read(look.getBookId(), look.getFileName()),
					look.getMimeType()));
			return new Figure(character.getLabel(), character.getPose(), references.size(), true, null, sceneLook);
		}
		var portrait = Optional.ofNullable(character.getPortraitId()).flatMap(portraitRepository::findById)
				.filter(found -> found.getStatus() == PortraitStatus.READY);
		if (portrait.isPresent()) {
			references.add(new SourceImage(imageStorage.read(portrait.get().getBookId(), portrait.get().getFileName()),
					portrait.get().getMimeType()));
			return new Figure(character.getLabel(), character.getPose(), references.size(), false,
					sceneLook == null ? portrait.get().getDescription() : null, sceneLook);
		}
		return new Figure(character.getLabel(), character.getPose(), null, false, character.getDescription(),
				sceneLook);
	}

	/**
	 * The newest READY image of the panel's anchor, the first wider panel of the same location and side, as a
	 * reference for the room and people; empty for an anchor itself and a panel whose view no other panel shows.
	 */
	private Optional<ComicPanelImage> anchor(ComicPanel panel) {
		var panels = panelRepository.findAllByComicIdOrderByPanelIndex(panel.getComicId());
		var anchorIndex = BackgroundPlanner.plan(views(panels), comicProperties.maxBackgrounds()).anchorByPanel()
				.get(panel.getPanelIndex());
		if (anchorIndex == null) {
			return Optional.empty();
		}
		return panels.stream()
				.filter(candidate -> candidate.getPanelIndex() == anchorIndex)
				.findFirst()
				.flatMap(anchor -> panelImageRepository.findFirstByPanelIdAndStatusOrderByVersionDesc(anchor.getId(),
						ImageStatus.READY));
	}

	/**
	 * The comic's image model with its price: the one it was created with, or the configured default for a comic made
	 * before models were recorded or whose model is no longer configured.
	 */
	private ComicProperties.ImageModel imageModel(Comic comic) {
		var image = comicProperties.image();
		if (comic.getImageModel() == null) {
			return image.defaultModel();
		}
		return image.find(comic.getImageModel()).orElseGet(() -> {
			log.warn("Comic image model no longer configured; using the default: comicId={}, imageModel={}, "
					 + "default={}", comic.getId(), comic.getImageModel(), image.model());
			return image.defaultModel();
		});
	}

	private String sceneSetting(Comic comic) {
		return settingRepository.findById(comic.getBookId()).map(BookSetting::getPromptLine).orElse(null);
	}

	private void completeImage(ComicPanelImage image, ComicPanel panel, PanelReviewLoop.Drawn drawn,
							   ComicProperties.ImageModel model) {
		var generated = drawn.image();
		var fileName = imageStorage.store(image.getBookId(), "comic_" + image.getComicId() + "_p"
															 + panel.getPanelIndex() + "_v" + image.getVersion(), generated.bytes(), generated.mimeType());
		var cost = model.pricing().cost(generated.inputTokens(), generated.outputTokens());
		image.setStatus(ImageStatus.READY);
		image.setFileName(fileName);
		image.setMimeType(generated.mimeType());
		image.setModel(model.name());
		image.setInputTokens(generated.inputTokens());
		image.setOutputTokens(generated.outputTokens());
		image.setCostUsd(cost);
		image.setErrorMessage(null);
		image.setReviewScore(drawn.reviewScore());
		image.setAttempts(drawn.attempts());
		var bubble = quietRegionFinder.find(generated.bytes());
		image.setBubbleX(bubble.map(QuietRegionFinder.Region::x).orElse(null));
		image.setBubbleY(bubble.map(QuietRegionFinder.Region::y).orElse(null));
		image.setBubbleWidth(bubble.map(QuietRegionFinder.Region::width).orElse(null));
		image.setBubbleHeight(bubble.map(QuietRegionFinder.Region::height).orElse(null));
		try {
			panelImageRepository.save(image);
		} catch (RuntimeException e) {
			deleteOrphan(image.getBookId(), fileName);
			throw e;
		}
		comicRepository.addUsage(image.getComicId(), 0, 0, BigDecimal.ZERO, cost);
		bookRepository.addPortraitUsage(image.getBookId(), 0, 0, BigDecimal.ZERO, cost);
		log.info("Panel image ready: imageId={}, comicId={}, panel={}, version={}, file={}, costUsd={}, "
				 + "reviewScore={}, attempts={}", image.getId(), image.getComicId(), panel.getPanelIndex(),
				image.getVersion(), fileName, cost, drawn.reviewScore(), drawn.attempts());
	}

	private void finishComic(Long comicId, List<Long> imageIds) {
		var images = panelImageRepository.findAllById(imageIds).stream()
				.sorted(Comparator.comparing(ComicPanelImage::getId))
				.toList();
		var failed = images.stream().filter(image -> image.getStatus() == ImageStatus.FAILED).toList();
		var comic = requireComic(comicId);
		if (!images.isEmpty() && failed.size() == images.size()) {
			comic.setStatus(ComicStatus.FAILED);
			comic.setErrorMessage(truncate("All panels failed; first: " + failed.getFirst().getErrorMessage()));
		} else {
			comic.setStatus(ComicStatus.READY);
		}
		comicRepository.save(comic);
		log.info("Comic finished: comicId={}, status={}, ready={}, failed={}", comicId, comic.getStatus(),
				images.size() - failed.size(), failed.size());
	}

	private void recordUsage(Comic comic, TokenUsage usage, BigDecimal cost, BigDecimal imageCost) {
		comicRepository.addUsage(comic.getId(), usage.inputTokens(), usage.outputTokens(), cost, imageCost);
		bookRepository.addPortraitUsage(comic.getBookId(), usage.inputTokens(), usage.outputTokens(), cost,
				imageCost);
	}

	private void markComicFailed(Long comicId, Exception cause) {
		try {
			comicRepository.findById(comicId).ifPresent(comic -> {
				comic.setStatus(ComicStatus.FAILED);
				comic.setErrorMessage(truncate(messageOf(cause)));
				comicRepository.save(comic);
			});
		} catch (RuntimeException e) {
			log.error("Could not record comic failure: comicId={}", comicId, e);
		}
	}

	private void markImageFailed(Long imageId, Exception cause) {
		try {
			panelImageRepository.findById(imageId).ifPresent(image -> {
				image.setStatus(ImageStatus.FAILED);
				image.setErrorMessage(truncate(messageOf(cause)));
				panelImageRepository.save(image);
			});
		} catch (RuntimeException e) {
			log.error("Could not record panel image failure: imageId={}", imageId, e);
		}
	}

	private void deleteOrphan(Long bookId, String fileName) {
		try {
			imageStorage.delete(bookId, fileName);
		} catch (RuntimeException e) {
			log.error("Could not delete image of unsaved comic row: bookId={}, file={}", bookId, fileName, e);
		}
	}

	private void requireAccepting(Long bookId) {
		archivedBookGuard.requireNotArchived(bookId);
		var book = bookRepository.findById(bookId)
				.orElseThrow(() -> new ResourceNotFoundException("Book " + bookId + " not found"));
		if (!ACCEPTING_STATUSES.contains(book.getStatus())) {
			throw new ConflictException("Book " + bookId + " is " + book.getStatus()
										+ "; comics need a finished extraction");
		}
	}

	private ComicPanelImage requireImage(Long imageId) {
		return panelImageRepository.findById(imageId)
				.orElseThrow(() -> new ResourceNotFoundException("Panel image " + imageId + " not found"));
	}

	private ComicPanelImage requireLetterable(Long imageId) {
		var image = requireImage(imageId);
		archivedBookGuard.requireNotArchived(image.getBookId());
		if (image.getStatus() != ImageStatus.READY) {
			throw new ConflictException("Panel image " + imageId + " is " + image.getStatus()
										+ "; letter it once it is READY");
		}
		return image;
	}

	/**
	 * Lettering covers every dialog line of the panel exactly once.
	 */
	private void requireLineIndexes(ComicPanelImage image, List<Integer> lineIndexes) {
		var expected = lineRepository.findAllByPanelIdInOrderByPanelIdAscLineIndexAsc(List.of(image.getPanelId()))
				.stream().map(ComicPanelLine::getLineIndex).collect(Collectors.toSet());
		var given = new HashSet<>(lineIndexes);
		if (given.size() != lineIndexes.size() || !given.equals(expected)) {
			throw new InvalidRequestException("Panel image " + image.getId() + " needs one item per dialog line "
											  + new TreeSet<>(expected) + "; got " + lineIndexes);
		}
	}

	private ComicPanelImageDto saveLettering(ComicPanelImage image, List<LetteringItem> items) {
		image.setLettering(items);
		var saved = panelImageRepository.save(image);
		log.info("Panel lettering saved: imageId={}, panelId={}, items={}", image.getId(), image.getPanelId(),
				items.size());
		return toImageDto(saved);
	}

	private static boolean hasBubbleArea(ComicPanelImage image) {
		return image.getBubbleX() != null;
	}

	private Comic requireComic(Long comicId) {
		return comicRepository.findById(comicId)
				.orElseThrow(() -> new ResourceNotFoundException("Comic " + comicId + " not found"));
	}

	private List<ComicPanelDto> panelDtos(Long comicId) {
		var panels = panelRepository.findAllByComicIdOrderByPanelIndex(comicId);
		var panelIds = panels.stream().map(ComicPanel::getId).toList();
		var characters = panelCharacterRepository.findAllByPanelIdInOrderByPanelIdAscLabelAsc(panelIds).stream()
				.collect(Collectors.groupingBy(ComicPanelCharacter::getPanelId));
		var lines = lineRepository.findAllByPanelIdInOrderByPanelIdAscLineIndexAsc(panelIds).stream()
				.collect(Collectors.groupingBy(ComicPanelLine::getPanelId));
		var images = panelImageRepository.findAllByComicIdOrderByPanelIdAscVersionAsc(comicId).stream()
				.collect(Collectors.groupingBy(ComicPanelImage::getPanelId));
		return panels.stream()
				.map(panel -> ComicPanelDto.builder()
						.id(panel.getId())
						.panelIndex(panel.getPanelIndex())
						.shot(panel.getShot())
						.aspect(panel.getAspect())
						.composition(panel.getComposition())
						.locationIndex(panel.getLocationIndex())
						.cameraFacing(panel.getCameraFacing())
						.backgroundId(panel.getBackgroundId())
						.extras(panel.getExtras())
						.sourceQuote(panel.getSourceQuote())
						.sourceStart(panel.getSourceStart())
						.sourceEnd(panel.getSourceEnd())
						.narration(panel.getNarration())
						.characters(characters.getOrDefault(panel.getId(), List.of()).stream()
								.map(ComicServiceImpl::toCharacterDto).toList())
						.lines(lines.getOrDefault(panel.getId(), List.of()).stream()
								.map(ComicServiceImpl::toLineDto).toList())
						.images(images.getOrDefault(panel.getId(), List.of()).stream()
								.map(ComicServiceImpl::toImageDto).toList())
						.build())
				.toList();
	}

	private static CharacterNameIndex<Member> nameIndex(List<Member> members) {
		return CharacterNameIndex.of(members, member -> Stream.concat(Stream.of(member.name()),
				member.aliases().stream()));
	}

	private static List<String> names(ComicScene scene) {
		return Stream.concat(scene.cast().stream(), scene.characters().stream())
				.flatMap(member -> Stream.concat(Stream.of(member.name()), member.aliases().stream()))
				.distinct()
				.toList();
	}

	private static String messageOf(Exception cause) {
		var root = cause instanceof java.util.concurrent.CompletionException && cause.getCause() != null
				? cause.getCause() : cause;
		return root.getClass().getSimpleName() + ": " + root.getMessage();
	}

	private static String truncate(String message) {
		return message.length() <= MAX_ERROR_LENGTH ? message : message.substring(0, MAX_ERROR_LENGTH);
	}

	private static String nullToEmpty(String value) {
		return value == null ? "" : value.strip();
	}

	private static boolean isBlank(String value) {
		return value == null || value.isBlank();
	}

	private static String blankToNull(String value) {
		return isBlank(value) ? null : value.strip();
	}

	private List<ComicBackground> backgrounds(Long comicId) {
		return backgroundRepository.findAllByComicIdInOrderByIdAsc(List.of(comicId));
	}

	/**
	 * The READY primary plate of the comic's first location, the one comics had before they had several.
	 */
	private static Optional<ComicBackground> mainBackground(List<ComicBackground> backgrounds) {
		return backgrounds.stream()
				.filter(background -> background.getLocationIndex() == 0 && background.getSourceBackgroundId() == null)
				.filter(background -> background.getStatus() == ImageStatus.READY)
				.findFirst();
	}

	/**
	 * @param locations null in comic lists
	 * @param panels    null in comic lists
	 */
	private static ComicDto toDto(Comic comic, List<ComicBackground> backgrounds, List<ComicLocation> locations,
								  List<ComicPanelDto> panels) {
		return ComicDto.builder()
				.id(comic.getId())
				.bookId(comic.getBookId())
				.sceneId(comic.getSceneId())
				.userPrompt(comic.getUserPrompt())
				.requestedPanelCount(comic.getRequestedPanelCount())
				.selectionReason(comic.getSelectionReason())
				.status(comic.getStatus())
				.scriptModel(comic.getScriptModel())
				.imageModel(comic.getImageModel())
				.sourceComicId(comic.getSourceComicId())
				.locations(locations == null ? null : locations.stream().map(ComicServiceImpl::toLocationDto).toList())
				.backgrounds(backgrounds.stream().map(ComicServiceImpl::toBackgroundDto).toList())
				.backgroundUrl(mainBackground(backgrounds).isPresent()
						? "/api/comics/" + comic.getId() + "/background" : null)
				.inputTokens(comic.getInputTokens())
				.outputTokens(comic.getOutputTokens())
				.costUsd(comic.getCostUsd())
				.imageCostUsd(comic.getImageCostUsd())
				.errorMessage(comic.getErrorMessage())
				.panels(panels)
				.createdAt(comic.getCreatedAt())
				.updatedAt(comic.getUpdatedAt())
				.build();
	}

	private static ComicLocationDto toLocationDto(ComicLocation location) {
		return ComicLocationDto.builder()
				.locationIndex(location.getLocationIndex())
				.name(location.getName())
				.description(location.getDescription())
				.roomLayout(location.getRoomLayout())
				.build();
	}

	private static ComicBackgroundDto toBackgroundDto(ComicBackground background) {
		return ComicBackgroundDto.builder()
				.id(background.getId())
				.locationIndex(background.getLocationIndex())
				.facing(background.getFacing())
				.sourceBackgroundId(background.getSourceBackgroundId())
				.status(background.getStatus())
				.model(background.getModel())
				.costUsd(background.getCostUsd())
				.errorMessage(background.getErrorMessage())
				.imageUrl(background.getStatus() == ImageStatus.READY
						? "/api/comic-backgrounds/" + background.getId() : null)
				.build();
	}

	private static ComicPanelCharacterDto toCharacterDto(ComicPanelCharacter character) {
		return ComicPanelCharacterDto.builder()
				.label(character.getLabel())
				.name(character.getName())
				.characterId(character.getCharacterId())
				.portraitId(character.getPortraitId())
				.pose(character.getPose())
				.build();
	}

	private static ComicPanelLineDto toLineDto(ComicPanelLine line) {
		return ComicPanelLineDto.builder()
				.lineIndex(line.getLineIndex())
				.speakerCharacterId(line.getSpeakerCharacterId())
				.speakerName(line.getSpeakerName())
				.text(line.getText())
				.startOffset(line.getStartOffset())
				.endOffset(line.getEndOffset())
				.delivery(line.getDelivery())
				.build();
	}

	private static ComicPanelImageDto toImageDto(ComicPanelImage image) {
		var ready = image.getStatus() == ImageStatus.READY;
		return ComicPanelImageDto.builder()
				.id(image.getId())
				.panelId(image.getPanelId())
				.version(image.getVersion())
				.status(image.getStatus())
				.userPrompt(image.getUserPrompt())
				.model(image.getModel())
				.costUsd(image.getCostUsd())
				.errorMessage(image.getErrorMessage())
				.reviewScore(image.getReviewScore())
				.attempts(image.getAttempts())
				.imageUrl(ready ? "/api/panel-images/" + image.getId() : null)
				.bubbleArea(ready && hasBubbleArea(image)
						? BubbleAreaDto.builder().x(image.getBubbleX()).y(image.getBubbleY())
						.width(image.getBubbleWidth()).height(image.getBubbleHeight()).build()
						: null)
				.bubbles(ready && hasBubbleArea(image) ? toBubbleDtos(image.getLettering()) : null)
				.captions(ready && !hasBubbleArea(image) ? toCaptionDtos(image.getLettering()) : null)
				.createdAt(image.getCreatedAt())
				.updatedAt(image.getUpdatedAt())
				.build();
	}

	private static List<BubbleDto> toBubbleDtos(List<LetteringItem> lettering) {
		return lettering == null ? null : lettering.stream()
				.map(item -> BubbleDto.builder()
						.lineIndex(item.lineIndex())
						.text(item.text())
						.x(item.x())
						.y(item.y())
						.width(item.width())
						.height(item.height())
						.tailX(item.tailX())
						.tailY(item.tailY())
						.seed(item.seed())
						.build())
				.toList();
	}

	private static List<CaptionDto> toCaptionDtos(List<LetteringItem> lettering) {
		return lettering == null ? null : lettering.stream()
				.map(item -> CaptionDto.builder().lineIndex(item.lineIndex()).text(item.text()).build())
				.toList();
	}

	private record Selection(ComicScene scene, String reason, SceneChoiceDto chosen,
							 List<SceneChoiceDto> alternatives, TokenUsage usage) {
	}

	private record SavedPanel(ComicPanel panel, List<ComicPanelCharacter> figures) {
	}

	private record LocatedText(String text, Integer start, Integer end) {
	}
}
