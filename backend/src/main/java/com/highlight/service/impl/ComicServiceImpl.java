package com.highlight.service.impl;

import com.highlight.ai.*;
import com.highlight.ai.ComicScriptInput.CastMember;
import com.highlight.ai.ImageGenerationClient.SourceImage;
import com.highlight.config.AppConfig;
import com.highlight.config.ComicProperties;
import com.highlight.config.ImageProperties;
import com.highlight.dto.*;
import com.highlight.entity.*;
import com.highlight.event.ComicDeletedEvent;
import com.highlight.exception.ConflictException;
import com.highlight.exception.NoMatchingSceneException;
import com.highlight.exception.ResourceNotFoundException;
import com.highlight.repository.*;
import com.highlight.service.ComicService;
import com.highlight.service.PortraitService;
import com.highlight.service.support.*;
import com.highlight.service.support.ComicPrompts.Figure;
import com.highlight.service.support.ComicPrompts.PanelInput;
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
 * executor. The job writes the script, waits for the portraits of the visible characters at the scene's offset,
 * draws the empty background and then every panel in parallel; image calls run on the portrait executor, so they
 * share its parallelism with portraits. A failed panel fails only itself.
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

	private final CostCalculator costCalculator;

	private final ComicProperties comicProperties;

	private final ImageProperties imageProperties;

	private final ApplicationEventPublisher eventPublisher;

	private final Executor comicExecutor;

	private final Executor imageExecutor;

	public ComicServiceImpl(ComicRepository comicRepository, ComicPanelRepository panelRepository,
							ComicPanelCharacterRepository panelCharacterRepository,
							ComicPanelLineRepository lineRepository, ComicPanelImageRepository panelImageRepository,
							BookRepository bookRepository, BookContentRepository contentRepository,
							CharacterPortraitRepository portraitRepository, ImageStyleRepository styleRepository,
							BookSettingRepository settingRepository, ComicSceneLoader sceneLoader,
							PortraitSubjectLoader subjectLoader, SceneSelectionClient selectionClient,
							ComicScriptClient scriptClient, ImageGenerationClient imageClient,
							PortraitService portraitService, ImageStorage imageStorage, QuoteLocator quoteLocator,
							CostCalculator costCalculator, ComicProperties comicProperties,
							ImageProperties imageProperties, ApplicationEventPublisher eventPublisher,
							@Qualifier(AppConfig.COMIC_EXECUTOR) Executor comicExecutor,
							@Qualifier(AppConfig.PORTRAIT_EXECUTOR) Executor imageExecutor) {
		this.comicRepository = comicRepository;
		this.panelRepository = panelRepository;
		this.panelCharacterRepository = panelCharacterRepository;
		this.lineRepository = lineRepository;
		this.panelImageRepository = panelImageRepository;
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
		this.costCalculator = costCalculator;
		this.comicProperties = comicProperties;
		this.imageProperties = imageProperties;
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
				.status(ComicStatus.PENDING)
				.backgroundStatus(ImageStatus.PENDING)
				.build());
		if (selection != null) {
			recordUsage(comic, selection.usage(), costCalculator.cost(selection.usage()), BigDecimal.ZERO);
		}
		var comicId = comic.getId();
		CompletableFuture.runAsync(() -> runComic(comicId), comicExecutor);
		log.info("Comic queued: comicId={}, bookId={}, sceneId={}, sceneIndex={}, panelCount={}, selected={}",
				comicId, bookId, scene.sceneId(), scene.sceneIndex(), request.getPanelCount(), selection != null);
		return ComicCreatedDto.builder()
				.comic(toDto(comic, null))
				.scene(selection == null ? null : selection.chosen())
				.alternatives(selection == null ? null : selection.alternatives())
				.build();
	}

	@Override
	public List<ComicDto> getComics(Long bookId) {
		if (!bookRepository.existsById(bookId)) {
			throw new ResourceNotFoundException("Book " + bookId + " not found");
		}
		return comicRepository.findAllByBookIdOrderByCreatedAtDesc(bookId).stream()
				.map(comic -> toDto(comic, null))
				.toList();
	}

	@Override
	public ComicDto getComic(Long comicId) {
		var comic = requireComic(comicId);
		return toDto(comic, panelDtos(comicId));
	}

	@Override
	@Transactional
	public void delete(Long comicId) {
		var comic = requireComic(comicId);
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
	public ComicImage getBackground(Long comicId) {
		var comic = requireComic(comicId);
		if (comic.getBackgroundStatus() != ImageStatus.READY) {
			throw new ResourceNotFoundException("Comic " + comicId + " has no background image");
		}
		return new ComicImage(imageStorage.read(comic.getBookId(), comic.getBackgroundFileName()),
				comic.getBackgroundMimeType());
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
			var script = writeScript(comic, scene, sceneText);
			var panels = savePanels(comic, scene, sceneText, script.result());
			var portraits = requestPortraits(panels, scene.startOffset());

			comic = requireComic(comicId);
			comic.setStatus(ComicStatus.DRAWING_BACKGROUND);
			comic.setScriptModel(scriptClient.model());
			comic.setBackgroundDescription(ComicPrompts.withoutNames(script.result().backgroundDescription().strip(),
					names(scene)));
			var style = styleRepository.findFirstByOrderByIdAsc()
					.orElseThrow(() -> new IllegalStateException("No image style is configured"));
			comic.setStyleId(style.getId());
			comic.setBackgroundStatus(ImageStatus.GENERATING);
			comic = comicRepository.save(comic);
			drawBackground(comic, scene, style);

			attachPortraits(panels, portraits, scene);
			comic = requireComic(comicId);
			comic.setStatus(ComicStatus.DRAWING_PANELS);
			comic = comicRepository.save(comic);
			var finalComic = comic;
			var imageIds = panels.stream().map(panel -> reserveImage(panel.panel(), finalComic, null).getId()).toList();
			CompletableFuture.allOf(imageIds.stream()
					.map(imageId -> CompletableFuture.runAsync(() -> drawPanel(imageId), imageExecutor))
					.toArray(CompletableFuture[]::new)).join();
			finishComic(comicId, imageIds);
		} catch (Exception e) {
			log.error("Comic generation failed: comicId={}", comicId, e);
			markComicFailed(comicId, e);
		}
	}

	private ExtractionResponse<ComicScript> writeScript(Comic comic, ComicScene scene, String sceneText) {
		var contextChars = comicProperties.contextChars();
		var beforeStart = Math.max(0, scene.startOffset() - contextChars);
		var before = contentRepository.findExcerpt(comic.getBookId(), beforeStart, scene.startOffset() - beforeStart);
		var after = contentRepository.findExcerpt(comic.getBookId(), scene.endOffset(), contextChars);
		var castIds = scene.cast().stream().map(Member::characterId).collect(Collectors.toSet());
		var input = new ComicScriptInput(nullToEmpty(before), sceneText, nullToEmpty(after), scene.location(),
				scene.locationDescription(), scene.timeOfDay(), scene.setting(),
				scene.cast().stream().map(member -> new CastMember(member.name(), member.aliases(), member.sex(),
						member.speaks())).toList(),
				scene.characters().stream().filter(member -> !castIds.contains(member.characterId()))
						.map(member -> new RosterEntry(member.name(), member.aliases())).toList(),
				comic.getUserPrompt(), comic.getRequestedPanelCount());
		var response = scriptClient.write(input);
		recordUsage(comic, response.usage(), costCalculator.cost(response.usage(), comicProperties.scriptPricing()),
				BigDecimal.ZERO);
		log.info("Comic script written: comicId={}, sceneId={}, panels={}", comic.getId(), scene.sceneId(),
				response.result().panels().size());
		return response;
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
	 */
	private void attachPortraits(List<SavedPanel> panels, Map<Long, CompletableFuture<PortraitDto>> portraits,
								 ComicScene scene) {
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
		var looks = new HashMap<Long, Optional<String>>();
		for (var figure : matched) {
			var portraitId = ready.get(figure.getCharacterId());
			figure.setPortraitId(portraitId);
			if (portraitId == null) {
				figure.setDescription(looks.computeIfAbsent(figure.getCharacterId(),
						characterId -> bookLooks(characterId, scene)).orElse(null));
			}
		}
		panelCharacterRepository.saveAll(matched);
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

	private void drawBackground(Comic comic, ComicScene scene, ImageStyle style) {
		var prompt = ComicPrompts.background(style.getPrompt(), scene.setting(), scene.location(), scene.timeOfDay(),
				comic.getBackgroundDescription());
		var image = CompletableFuture.supplyAsync(() -> imageClient.generate(prompt, List.of(),
				PanelAspect.WIDE.ratio()), imageExecutor).join();
		var fileName = imageStorage.store(comic.getBookId(), "comic_" + comic.getId() + "_bg", image.bytes(),
				image.mimeType());
		comic.setBackgroundStatus(ImageStatus.READY);
		comic.setBackgroundFileName(fileName);
		comic.setBackgroundMimeType(image.mimeType());
		try {
			comicRepository.save(comic);
		} catch (RuntimeException e) {
			deleteOrphan(comic.getBookId(), fileName);
			throw e;
		}
		recordUsage(comic, new TokenUsage(0, 0), BigDecimal.ZERO,
				imageProperties.pricing().cost(image.inputTokens(), image.outputTokens()));
		log.info("Comic background ready: comicId={}, file={}", comic.getId(), fileName);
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
					.filter(comic -> comic.getStatus() == ComicStatus.FAILED
									 && comic.getBackgroundStatus() == ImageStatus.READY)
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
			if (comic.getBackgroundStatus() == ImageStatus.READY) {
				references.add(new SourceImage(imageStorage.read(comic.getBookId(), comic.getBackgroundFileName()),
						comic.getBackgroundMimeType()));
				backgroundImage = references.size();
			}
			var figures = new ArrayList<Figure>();
			for (var character : panelCharacterRepository.findAllByPanelIdInOrderByPanelIdAscLabelAsc(
					List.of(panel.getId()))) {
				var portrait = Optional.ofNullable(character.getPortraitId()).flatMap(portraitRepository::findById)
						.filter(found -> found.getStatus() == PortraitStatus.READY);
				Integer referenceImage = null;
				if (portrait.isPresent()) {
					references.add(new SourceImage(imageStorage.read(portrait.get().getBookId(),
							portrait.get().getFileName()), portrait.get().getMimeType()));
					referenceImage = references.size();
				}
				figures.add(new Figure(character.getLabel(), character.getPose(), referenceImage,
						portrait.map(CharacterPortrait::getDescription).orElse(character.getDescription())));
			}
			var setting = sceneSetting(comic);
			var prompt = ComicPrompts.panel(style.getPrompt(), new PanelInput(panel.getShot(), panel.getComposition(),
					panel.getExtras(), figures, backgroundImage, setting, image.getUserPrompt()));
			var generated = imageClient.generate(prompt, references, panel.getAspect().ratio());
			completeImage(image, panel, generated);
			return true;
		} catch (Exception e) {
			log.error("Panel image failed: imageId={}, comicId={}", imageId, image == null ? null : image.getComicId(),
					e);
			markImageFailed(imageId, e);
			return false;
		}
	}

	private String sceneSetting(Comic comic) {
		return settingRepository.findById(comic.getBookId()).map(BookSetting::getPromptLine).orElse(null);
	}

	private void completeImage(ComicPanelImage image, ComicPanel panel, GeneratedImage generated) {
		var fileName = imageStorage.store(image.getBookId(), "comic_" + image.getComicId() + "_p"
															 + panel.getPanelIndex() + "_v" + image.getVersion(), generated.bytes(), generated.mimeType());
		var cost = imageProperties.pricing().cost(generated.inputTokens(), generated.outputTokens());
		image.setStatus(ImageStatus.READY);
		image.setFileName(fileName);
		image.setMimeType(generated.mimeType());
		image.setModel(imageClient.model());
		image.setInputTokens(generated.inputTokens());
		image.setOutputTokens(generated.outputTokens());
		image.setCostUsd(cost);
		image.setErrorMessage(null);
		try {
			panelImageRepository.save(image);
		} catch (RuntimeException e) {
			deleteOrphan(image.getBookId(), fileName);
			throw e;
		}
		comicRepository.addUsage(image.getComicId(), 0, 0, BigDecimal.ZERO, cost);
		bookRepository.addPortraitUsage(image.getBookId(), 0, 0, BigDecimal.ZERO, cost);
		log.info("Panel image ready: imageId={}, comicId={}, panel={}, version={}, file={}, costUsd={}",
				image.getId(), image.getComicId(), panel.getPanelIndex(), image.getVersion(), fileName, cost);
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
				if (comic.getBackgroundStatus() != ImageStatus.READY) {
					comic.setBackgroundStatus(ImageStatus.FAILED);
				}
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
		var book = bookRepository.findById(bookId)
				.orElseThrow(() -> new ResourceNotFoundException("Book " + bookId + " not found"));
		if (!ACCEPTING_STATUSES.contains(book.getStatus())) {
			throw new ConflictException("Book " + bookId + " is " + book.getStatus()
										+ "; comics need a finished extraction");
		}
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
						.extras(panel.getExtras())
						.sourceQuote(panel.getSourceQuote())
						.sourceStart(panel.getSourceStart())
						.sourceEnd(panel.getSourceEnd())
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

	private static ComicDto toDto(Comic comic, List<ComicPanelDto> panels) {
		return ComicDto.builder()
				.id(comic.getId())
				.bookId(comic.getBookId())
				.sceneId(comic.getSceneId())
				.userPrompt(comic.getUserPrompt())
				.requestedPanelCount(comic.getRequestedPanelCount())
				.selectionReason(comic.getSelectionReason())
				.status(comic.getStatus())
				.scriptModel(comic.getScriptModel())
				.backgroundDescription(comic.getBackgroundDescription())
				.backgroundStatus(comic.getBackgroundStatus())
				.backgroundUrl(comic.getBackgroundStatus() == ImageStatus.READY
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
				.build();
	}

	private static ComicPanelImageDto toImageDto(ComicPanelImage image) {
		return ComicPanelImageDto.builder()
				.id(image.getId())
				.panelId(image.getPanelId())
				.version(image.getVersion())
				.status(image.getStatus())
				.userPrompt(image.getUserPrompt())
				.model(image.getModel())
				.costUsd(image.getCostUsd())
				.errorMessage(image.getErrorMessage())
				.imageUrl(image.getStatus() == ImageStatus.READY ? "/api/panel-images/" + image.getId() : null)
				.createdAt(image.getCreatedAt())
				.updatedAt(image.getUpdatedAt())
				.build();
	}

	private record Selection(ComicScene scene, String reason, SceneChoiceDto chosen,
							 List<SceneChoiceDto> alternatives, TokenUsage usage) {
	}

	private record SavedPanel(ComicPanel panel, List<ComicPanelCharacter> figures) {
	}

	private record LocatedText(String text, Integer start, Integer end) {
	}
}
