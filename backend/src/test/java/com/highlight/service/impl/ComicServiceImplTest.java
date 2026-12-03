package com.highlight.service.impl;

import com.highlight.ai.*;
import com.highlight.ai.ComicScriptInput.CastMember;
import com.highlight.ai.ImageGenerationClient.SourceImage;
import com.highlight.config.AnthropicProperties;
import com.highlight.config.ComicProperties;
import com.highlight.config.ImageProperties;
import com.highlight.dto.*;
import com.highlight.entity.*;
import com.highlight.event.ComicDeletedEvent;
import com.highlight.exception.ConflictException;
import com.highlight.exception.InvalidRequestException;
import com.highlight.exception.NoMatchingSceneException;
import com.highlight.exception.ResourceNotFoundException;
import com.highlight.repository.*;
import com.highlight.service.PortraitService;
import com.highlight.service.support.*;
import com.highlight.service.support.ComicPrompts.Figure;
import com.highlight.service.support.ComicPrompts.PanelInput;
import com.highlight.service.support.ComicPrompts.SceneLook;
import com.highlight.service.support.ComicScene.Member;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ComicServiceImplTest {

	private static final Long BOOK_ID = 1L;

	private static final Long SCENE_ID = 10L;

	private static final Long COMIC_ID = 100L;

	private static final int SCENE_START = 1000;

	private static final int SCENE_END = 1100;

	private static final String SCENE_TEXT = "He looked at her. \"She is tolerable,\" said Mr. Darcy. \"Not handsome,\" "
											 + "he added, \"enough to tempt me.\" Elizabeth laughed.";

	private static final String STYLE = "inked";

	private static final String SETTING = "Regency England";

	private static final String MODEL = "gemini-3.1-flash-image";

	private static final String PRO_MODEL = "gemini-3-pro-image";

	/**
	 * 100 x 2.00 + 1000 x 120.00 per million tokens.
	 */
	private static final BigDecimal PRO_IMAGE_COST = new BigDecimal("0.120200");

	private static final String SCRIPT_MODEL = "claude-sonnet-5-5";

	private static final byte[] BACKGROUND_BYTES = "background".getBytes(StandardCharsets.UTF_8);

	private static final byte[] FRONT_BYTES = "front".getBytes(StandardCharsets.UTF_8);

	private static final byte[] CORRIDOR_BYTES = "corridor".getBytes(StandardCharsets.UTF_8);

	private static final byte[] PORTRAIT_BYTES = "portrait".getBytes(StandardCharsets.UTF_8);

	private static final byte[] PANEL_BYTES = "panel".getBytes(StandardCharsets.UTF_8);

	private static final byte[] LOOK_BYTES = "look".getBytes(StandardCharsets.UTF_8);

	private static final SceneLook NIGHTSHIRT_LOOK = new SceneLook("a white nightshirt", null, "a candle");

	private static final String NIGHTSHIRT = "Outfit: a white nightshirt. Carries: a candle.";

	private static final TokenUsage SCRIPT_USAGE = new TokenUsage(900, 400);

	private static final TokenUsage SELECTION_USAGE = new TokenUsage(300, 60);

	/**
	 * 900 x 2.00 + 400 x 10.00 per million tokens.
	 */
	private static final BigDecimal SCRIPT_COST = new BigDecimal("0.005800");

	/**
	 * 300 x 1.00 + 60 x 5.00 per million tokens.
	 */
	private static final BigDecimal SELECTION_COST = new BigDecimal("0.000600");

	/**
	 * 100 x 0.30 + 1000 x 30.00 per million tokens.
	 */
	private static final BigDecimal IMAGE_COST = new BigDecimal("0.030030");

	private static final Member DARCY = new Member(5L, "Darcy", List.of("Mr. Darcy"), CharacterSex.MALE, true);

	private static final Member ELIZABETH = new Member(6L, "Elizabeth", List.of(), CharacterSex.FEMALE, false);

	private static final Member JANE = new Member(7L, "Jane", List.of(), CharacterSex.FEMALE, false);

	private static final ComicScene SCENE = new ComicScene(SCENE_ID, BOOK_ID, 3, SCENE_START, SCENE_END,
			"A ball.", "Assembly rooms", "a crowded ballroom", TimeOfDay.EVENING, List.of(DARCY, ELIZABETH),
			List.of(DARCY, ELIZABETH, JANE), SETTING);

	@Mock
	private ComicRepository comicRepository;

	@Mock
	private ComicPanelRepository panelRepository;

	@Mock
	private ComicPanelCharacterRepository panelCharacterRepository;

	@Mock
	private ComicPanelLineRepository lineRepository;

	@Mock
	private ComicPanelImageRepository panelImageRepository;

	@Mock
	private ComicCharacterLookRepository lookRepository;

	@Mock
	private ComicLocationRepository locationRepository;

	@Mock
	private ComicBackgroundRepository backgroundRepository;

	@Mock
	private ScriptReviewLoop scriptReviewLoop;

	@Mock
	private PanelReviewLoop reviewLoop;

	@Mock
	private BookRepository bookRepository;

	@Mock
	private BookContentRepository contentRepository;

	@Mock
	private CharacterPortraitRepository portraitRepository;

	@Mock
	private ImageStyleRepository styleRepository;

	@Mock
	private BookSettingRepository settingRepository;

	@Mock
	private ComicSceneLoader sceneLoader;

	@Mock
	private PortraitSubjectLoader subjectLoader;

	@Mock
	private SceneSelectionClient selectionClient;

	@Mock
	private ComicScriptClient scriptClient;

	@Mock
	private ImageGenerationClient imageClient;

	@Mock
	private PortraitService portraitService;

	@Mock
	private ImageStorage imageStorage;

	@Mock
	private ArchivedBookGuard archivedBookGuard;

	@Mock
	private ApplicationEventPublisher eventPublisher;

	private final Map<Long, Comic> comics = new LinkedHashMap<>();

	private final Map<Long, ComicPanel> panels = new LinkedHashMap<>();

	private final Map<Long, ComicPanelCharacter> figures = new LinkedHashMap<>();

	private final Map<Long, ComicPanelLine> lines = new LinkedHashMap<>();

	private final Map<Long, ComicPanelImage> images = new LinkedHashMap<>();

	private final Map<Long, ComicCharacterLook> looks = new LinkedHashMap<>();

	private final Map<Long, ComicBackground> backgrounds = new LinkedHashMap<>();

	private final Map<Long, ComicLocation> locations = new LinkedHashMap<>();

	private final List<Runnable> queuedJobs = new ArrayList<>();

	private Book book;

	@BeforeEach
	void setUp() {
		book = Book.builder().id(BOOK_ID).status(BookStatus.READY).build();
		givenRows();
	}

	@Test
	void create_withScene_queuesPendingComicWithoutSelection() {
		// given
		var service = service(queuedJobs::add);
		givenReadyBook();
		when(sceneLoader.load(SCENE_ID)).thenReturn(SCENE);

		// when
		var actual = service.create(BOOK_ID, ComicRequest.builder().sceneId(SCENE_ID).panelCount(4).build());

		// then
		var expectedComic = ComicDto.builder().id(COMIC_ID).bookId(BOOK_ID).sceneId(SCENE_ID).requestedPanelCount(4)
				.imageModel(MODEL)
				.status(ComicStatus.PENDING).backgrounds(List.of()).costUsd(BigDecimal.ZERO)
				.imageCostUsd(BigDecimal.ZERO).build();
		assertEquals(ComicCreatedDto.builder().comic(expectedComic).build(), actual);
		assertEquals(1, queuedJobs.size());
		verify(selectionClient, never()).select(anyString(), anyList());
	}

	@Test
	void create_withPrompt_selectsSceneAndReturnsValidAlternatives() {
		// given
		var service = service(queuedJobs::add);
		givenReadyBook();
		var options = List.of(option(10L, 3, "A ball."), option(20L, 5, "A walk."), option(30L, 8, "A letter."));
		when(sceneLoader.sceneOptions(BOOK_ID)).thenReturn(options);
		when(selectionClient.select("first meeting", options)).thenReturn(new ExtractionResponse<>(
				new SceneSelection(true, 3, "They meet at the ball.", List.of(
						new SceneSelection.Alternative(3, "same scene"),
						new SceneSelection.Alternative(99, "unknown scene"),
						new SceneSelection.Alternative(8, "They talk in the letter."),
						new SceneSelection.Alternative(8, "duplicate"),
						new SceneSelection.Alternative(5, "They walk."))), SELECTION_USAGE));
		when(sceneLoader.load(SCENE_ID)).thenReturn(SCENE);

		// when
		var actual = service.create(BOOK_ID, ComicRequest.builder().prompt(" first meeting ").build());

		// then
		assertEquals(SceneChoiceDto.builder().sceneId(10L).sceneIndex(3).summary("A ball.")
				.reason("They meet at the ball.").build(), actual.getScene());
		assertEquals(List.of(
				SceneChoiceDto.builder().sceneId(30L).sceneIndex(8).summary("A letter.")
						.reason("They talk in the letter.").build(),
				SceneChoiceDto.builder().sceneId(20L).sceneIndex(5).summary("A walk.").reason("They walk.").build()),
				actual.getAlternatives());
		var comic = comics.get(COMIC_ID);
		assertEquals(List.of("first meeting", "They meet at the ball."), List.of(comic.getUserPrompt(),
				comic.getSelectionReason()));
		verify(comicRepository).addUsage(COMIC_ID, 300, 60, SELECTION_COST, BigDecimal.ZERO);
		verify(bookRepository).addPortraitUsage(BOOK_ID, 300, 60, SELECTION_COST, BigDecimal.ZERO);
	}

	@Test
	void create_promptMatchesNoScene_shouldThrowExceptionAndRecordUsage() {
		// given
		var service = service(queuedJobs::add);
		givenReadyBook();
		var options = List.of(option(10L, 3, "A ball."));
		when(sceneLoader.sceneOptions(BOOK_ID)).thenReturn(options);
		when(selectionClient.select("a dragon fight", options)).thenReturn(new ExtractionResponse<>(
				new SceneSelection(false, 0, "There is no dragon.", List.of()), SELECTION_USAGE));
		var request = ComicRequest.builder().prompt("a dragon fight").build();

		// when
		var exception = assertThrows(NoMatchingSceneException.class, () -> service.create(BOOK_ID, request));

		// then
		assertEquals("No scene matches the prompt: There is no dragon.", exception.getMessage());
		verify(bookRepository).addPortraitUsage(BOOK_ID, 300, 60, SELECTION_COST, BigDecimal.ZERO);
		assertTrue(comics.isEmpty());
	}

	@Test
	void create_bookWithoutScenes_shouldThrowException() {
		// given
		var service = service(queuedJobs::add);
		givenReadyBook();
		when(sceneLoader.sceneOptions(BOOK_ID)).thenReturn(List.of());
		var request = ComicRequest.builder().prompt("anything").build();

		// when / then
		assertThrows(NoMatchingSceneException.class, () -> service.create(BOOK_ID, request));
		verify(selectionClient, never()).select(anyString(), anyList());
	}

	@ParameterizedTest
	@EnumSource(value = BookStatus.class, names = {"UPLOADED", "EXTRACTING_CHARACTERS", "EXTRACTING_SCENES",
			"FAILED"})
	void create_bookNotExtracted_shouldThrowException(BookStatus status) {
		// given
		var service = service(queuedJobs::add);
		book.setStatus(status);
		givenReadyBook();
		var request = ComicRequest.builder().sceneId(SCENE_ID).build();

		// when / then
		assertThrows(ConflictException.class, () -> service.create(BOOK_ID, request));
		assertTrue(comics.isEmpty());
	}

	@Test
	void create_unknownBook_shouldThrowException() {
		// given
		var service = service(queuedJobs::add);
		when(bookRepository.findById(BOOK_ID)).thenReturn(Optional.empty());
		var request = ComicRequest.builder().sceneId(SCENE_ID).build();

		// when / then
		assertThrows(ResourceNotFoundException.class, () -> service.create(BOOK_ID, request));
	}

	@Test
	void create_sceneOfOtherBook_shouldThrowException() {
		// given
		var service = service(queuedJobs::add);
		givenReadyBook();
		when(sceneLoader.load(SCENE_ID)).thenReturn(scene(2L, SCENE_START, SCENE_END));
		var request = ComicRequest.builder().sceneId(SCENE_ID).build();

		// when / then
		assertThrows(ResourceNotFoundException.class, () -> service.create(BOOK_ID, request));
		assertTrue(comics.isEmpty());
	}

	@Test
	void create_sceneWithoutOffsets_shouldThrowException() {
		// given
		var service = service(queuedJobs::add);
		givenReadyBook();
		when(sceneLoader.load(SCENE_ID)).thenReturn(scene(BOOK_ID, null, null));
		var request = ComicRequest.builder().sceneId(SCENE_ID).build();

		// when / then
		assertThrows(ConflictException.class, () -> service.create(BOOK_ID, request));
		assertTrue(comics.isEmpty());
	}

	@Test
	void runComic_drawsBackgroundAndPanelsWithResolvedCharactersAndLocatedLines() {
		// given
		var service = service(Runnable::run);
		givenReadyBook();
		givenSceneAndText();
		givenScript(script(), null, "female; dark curls; white muslin gown worn by someone");
		givenStyleAndSetting();
		when(portraitService.ensurePortrait(5L, SCENE_START)).thenReturn(CompletableFuture.completedFuture(
				PortraitDto.builder().id(50L).status(PortraitStatus.READY).build()));
		when(portraitService.ensurePortrait(6L, SCENE_START)).thenReturn(CompletableFuture.completedFuture(
				PortraitDto.builder().id(60L).status(PortraitStatus.FAILED).build()));
		var hair = CharacterObservation.builder().id(61L).kind(ObservationKind.APPEARANCE)
				.category(ObservationCategory.HAIR).description("dark curls").startOffset(500).build();
		var gown = CharacterObservation.builder().id(62L).kind(ObservationKind.CLOTHING)
				.category(ObservationCategory.OUTFIT).description("white muslin gown worn by Elizabeth")
				.startOffset(900).build();
		var later = CharacterObservation.builder().id(63L).kind(ObservationKind.CLOTHING)
				.category(ObservationCategory.OUTERWEAR).description("muddy petticoat").startOffset(5000)
				.temporary(true).build();
		when(subjectLoader.load(6L)).thenReturn(new PortraitSubject(6L, BOOK_ID, CharacterSex.FEMALE,
				List.of(hair, gown, later), 0, 3, 1, SceneBoundaries.NONE));
		when(portraitRepository.findById(50L)).thenReturn(Optional.of(CharacterPortrait.builder().id(50L)
				.bookId(BOOK_ID).characterId(5L).status(PortraitStatus.READY).fileName("char_5_1_0.png")
				.mimeType("image/png").description("tall man").build()));
		givenBackground();
		when(imageStorage.read(BOOK_ID, "char_5_1_0.png")).thenReturn(PORTRAIT_BYTES);
		var background = new SourceImage(BACKGROUND_BYTES, "image/png");
		when(imageClient.generateWith(MODEL, ComicPrompts.panel(STYLE, new PanelInput(PanelShot.ESTABLISHING,
						"[A] watches someone dance", null, List.of(new Figure("A", "stands stiffly by someone", 2,
						false, "tall man", null)), 1, CameraFacing.BACK, null, null, null, SETTING, null)),
						List.of(background,
						new SourceImage(PORTRAIT_BYTES, "image/png")), "16:9")).thenReturn(image(PANEL_BYTES));
		when(imageClient.generateWith(MODEL, ComicPrompts.panel(STYLE, new PanelInput(PanelShot.CLOSE_UP,
				"[A] laughs while [B] watches", "two footmen", List.of(
				new Figure("A", "laughs", null, false, "female; dark curls; white muslin gown worn by someone", null),
				new Figure("B", "watches", null, false, "young man in a red coat", null)), 1, CameraFacing.BACK, 2, null,
				null, SETTING, null)), List.of(background, new SourceImage(PANEL_BYTES, "image/png")), "1:1"))
				.thenReturn(image(PANEL_BYTES));
		when(imageStorage.read(BOOK_ID, "comic_100_p0_v1.png")).thenReturn(PANEL_BYTES);
		when(imageStorage.store(BOOK_ID, "comic_100_p0_v1", PANEL_BYTES, "image/png"))
				.thenReturn("comic_100_p0_v1.png");
		when(imageStorage.store(BOOK_ID, "comic_100_p1_v1", PANEL_BYTES, "image/png"))
				.thenReturn("comic_100_p1_v1.png");

		// when
		service.create(BOOK_ID, ComicRequest.builder().sceneId(SCENE_ID).build());

		// then
		var tolerable = SCENE_START + SCENE_TEXT.indexOf("She is tolerable");
		var tempt = SCENE_TEXT.indexOf("enough to tempt me");
		var expected = ComicDto.builder().id(COMIC_ID).bookId(BOOK_ID).sceneId(SCENE_ID).status(ComicStatus.READY)
				.scriptModel(SCRIPT_MODEL).imageModel(MODEL)
				.locations(List.of(ComicLocationDto.builder().locationIndex(0).name("ballroom")
						.description("an empty ballroom").build()))
				.backgrounds(List.of(readyBackground(700L, 0, CameraFacing.BACK, null)))
				.backgroundUrl("/api/comics/100/background")
				.costUsd(BigDecimal.ZERO).imageCostUsd(BigDecimal.ZERO)
				.panels(List.of(
						ComicPanelDto.builder().id(200L).panelIndex(0).shot(PanelShot.ESTABLISHING)
								.aspect(PanelAspect.WIDE).composition("[A] watches someone dance").backgroundId(700L)
								.sourceQuote("He looked at her").sourceStart(SCENE_START).sourceEnd(SCENE_START + 16)
								.narration("He looked at her")
								.characters(List.of(ComicPanelCharacterDto.builder().label("A").name("Mr. Darcy")
										.characterId(5L).portraitId(50L).pose("stands stiffly by someone").build()))
								.lines(List.of(ComicPanelLineDto.builder().lineIndex(0).speakerCharacterId(5L)
										.speakerName("Darcy").text("She is tolerable").startOffset(tolerable)
										.endOffset(tolerable + 16).delivery("coldly").build()))
								.images(List.of(readyImage(500L, 200L)))
								.build(),
						ComicPanelDto.builder().id(201L).panelIndex(1).shot(PanelShot.CLOSE_UP)
								.aspect(PanelAspect.SQUARE).composition("[A] laughs while [B] watches").backgroundId(700L)
								.extras("two footmen")
								.characters(List.of(
										ComicPanelCharacterDto.builder().label("A").name("Elizabeth").characterId(6L)
												.pose("laughs").build(),
										ComicPanelCharacterDto.builder().label("B").name("Stranger").pose("watches")
												.build()))
								.lines(List.of(
										ComicPanelLineDto.builder().lineIndex(0).speakerCharacterId(5L)
												.speakerName("Mr. Darcy").text("Not handsome enough to tempt me")
												.startOffset(SCENE_START + tempt)
												.endOffset(SCENE_START + tempt + 18).delivery("sneering, quietly")
												.build(),
										ComicPanelLineDto.builder().lineIndex(1).speakerName("Nobody")
												.text("Completely invented words here").build()))
								.images(List.of(readyImage(501L, 201L)))
								.build()))
				.build();
		assertEquals(expected, service.getComic(COMIC_ID));
		assertEquals(1L, comics.get(COMIC_ID).getStyleId());
		verify(portraitService, never()).ensurePortrait(eq(7L), anyInt());
		verify(comicRepository).addUsage(COMIC_ID, 900, 400, SCRIPT_COST, BigDecimal.ZERO);
		verify(bookRepository).addPortraitUsage(BOOK_ID, 900, 400, SCRIPT_COST, BigDecimal.ZERO);
		verify(comicRepository, times(3)).addUsage(COMIC_ID, 0, 0, BigDecimal.ZERO, IMAGE_COST);
		verify(bookRepository, times(3)).addPortraitUsage(BOOK_ID, 0, 0, BigDecimal.ZERO, IMAGE_COST);
	}

	@Test
	void runComic_repairedScript_isTheOneSaved() {
		// given
		var service = service(Runnable::run);
		givenReadyBook();
		givenSceneAndText();
		var written = script("an empty ballroom", List.of(panel(PanelShot.WIDE, PanelAspect.WIDE, List.of(),
				"the hall", List.of(new ComicScript.Line("Darcy", "Not handsome enough to tempt me", "")), null)));
		var repaired = script("an empty ballroom", List.of(panel(PanelShot.WIDE, PanelAspect.WIDE, List.of(),
				"the hall", List.of(new ComicScript.Line("Darcy", "She is tolerable", "")), null)));
		givenReviewedScript(written, repaired, null, null);
		when(styleRepository.findFirstByOrderByIdAsc()).thenReturn(Optional.empty());

		// when
		service.create(BOOK_ID, ComicRequest.builder().sceneId(SCENE_ID).build());

		// then
		assertEquals(List.of("She is tolerable"), lines.values().stream().map(ComicPanelLine::getText).toList());
	}

	@Test
	void runComic_portraitRequestFails_drawsCharacterWithoutReference() {
		// given
		var service = service(Runnable::run);
		givenReadyBook();
		givenSceneAndText();
		givenScript(script("an empty ballroom", List.of(panel(PanelShot.MEDIUM, PanelAspect.PORTRAIT,
				List.of(new ComicScript.Figure("Darcy", "bows", "")), "[A] bows", List.of(), null))), "male", null);
		when(subjectLoader.load(5L)).thenReturn(new PortraitSubject(5L, BOOK_ID, CharacterSex.MALE, List.of(), 0, 1,
				1, SceneBoundaries.NONE));
		givenStyleAndSetting();
		when(portraitService.ensurePortrait(5L, SCENE_START)).thenThrow(new ConflictException("not ready"));
		givenBackground();
		when(imageClient.generateWith(MODEL,
				ComicPrompts.panel(STYLE, new PanelInput(PanelShot.MEDIUM, "[A] bows", null,
						List.of(new Figure("A", "bows", null, false, "male", null)), 1, CameraFacing.BACK, null, null,
								null, SETTING, null)),
				List.of(new SourceImage(BACKGROUND_BYTES, "image/png")), "3:4")).thenReturn(image(PANEL_BYTES));
		when(imageStorage.store(BOOK_ID, "comic_100_p0_v1", PANEL_BYTES, "image/png"))
				.thenReturn("comic_100_p0_v1.png");

		// when
		service.create(BOOK_ID, ComicRequest.builder().sceneId(SCENE_ID).build());

		// then
		assertEquals(ComicStatus.READY, comics.get(COMIC_ID).getStatus());
		assertNull(figures.get(300L).getPortraitId());
		assertEquals("male", figures.get(300L).getDescription());
	}

	@Test
	void runComic_unknownPersonInSeveralPanels_reusesFirstLooksAndBookLooksFailureLeavesNone() {
		// given
		var service = service(Runnable::run);
		givenReadyBook();
		givenSceneAndText();
		givenScript(script("an empty ballroom", List.of(
				panel(PanelShot.WIDE, PanelAspect.WIDE, List.of(new ComicScript.Figure("Stranger", "enters", "a tall "
						+ "soldier"), new ComicScript.Figure("Jane", "sits", "")), "[A] enters", List.of(), null),
				panel(PanelShot.WIDE, PanelAspect.WIDE, List.of(new ComicScript.Figure("stranger", "bows",
						"a short sailor")), "[A] bows", List.of(), null))));
		givenStyleAndSetting();
		when(portraitService.ensurePortrait(7L, SCENE_START)).thenReturn(CompletableFuture.failedFuture(
				new IllegalStateException("gemini down")));
		when(subjectLoader.load(7L)).thenThrow(new IllegalStateException("db down"));
		givenBackground();
		when(imageClient.generateWith(eq(MODEL),
				contains("Panel: person A"), anyList(), eq("16:9"))).thenReturn(image(PANEL_BYTES));
		when(imageStorage.store(eq(BOOK_ID), startsWith("comic_100_p"), eq(PANEL_BYTES), eq("image/png")))
				.thenReturn("comic_100_p0_v1.png");

		// when
		service.create(BOOK_ID, ComicRequest.builder().sceneId(SCENE_ID).build());

		// then
		assertEquals(List.of("a tall soldier", "a tall soldier"), List.of(figures.get(300L).getDescription(),
				figures.get(302L).getDescription()));
		assertNull(figures.get(301L).getDescription());
		verify(imageClient, times(2)).generateWith(eq(MODEL),
				contains("Person A: a tall soldier"), anyList(), eq("16:9"));
	}

	@Test
	void runComic_scriptFails_marksComicFailed() {
		// given
		var service = service(Runnable::run);
		givenReadyBook();
		givenSceneAndText();
		when(scriptClient.write(scriptInput())).thenThrow(new ExtractionException("Model stopped with refusal"));

		// when
		service.create(BOOK_ID, ComicRequest.builder().sceneId(SCENE_ID).build());

		// then
		var comic = comics.get(COMIC_ID);
		assertEquals(List.of(ComicStatus.FAILED, "ExtractionException: Model stopped with refusal"),
				List.of(comic.getStatus(), comic.getErrorMessage()));
		assertTrue(backgrounds.isEmpty());
		verify(imageClient, never()).generateWith(anyString(), anyString(), anyList(), anyString());
	}

	@Test
	void runComic_backgroundBlocked_drawsPanelsWithoutIt() {
		// given
		var service = service(Runnable::run);
		givenReadyBook();
		givenSceneAndText();
		givenScript(script("an empty ballroom", List.of(panel(PanelShot.WIDE, PanelAspect.WIDE, List.of(),
				"a ballroom", List.of(), null))));
		givenStyleAndSetting();
		when(imageClient.generateWith(MODEL, backgroundPrompt(), List.of(), "16:9"))
				.thenThrow(new ImageGenerationException("Prompt blocked: SAFETY"));
		when(imageClient.generateWith(MODEL, ComicPrompts.panel(STYLE, new PanelInput(PanelShot.WIDE, "a ballroom",
				null, List.of(), null, null, null, null, null, SETTING, null)), List.of(), "16:9"))
				.thenReturn(image(PANEL_BYTES));
		when(imageStorage.store(BOOK_ID, "comic_100_p0_v1", PANEL_BYTES, "image/png"))
				.thenReturn("comic_100_p0_v1.png");

		// when
		service.create(BOOK_ID, ComicRequest.builder().sceneId(SCENE_ID).build());

		// then
		var background = backgrounds.get(700L);
		assertEquals(List.of(ImageStatus.FAILED, "ImageGenerationException: Prompt blocked: SAFETY", ComicStatus.READY,
				ImageStatus.READY), List.of(background.getStatus(), background.getErrorMessage(),
				comics.get(COMIC_ID).getStatus(), images.get(500L).getStatus()));
	}

	@Test
	void runComic_everyPanelFails_marksComicFailedWithFirstError() {
		// given
		var service = service(Runnable::run);
		givenReadyBook();
		givenSceneAndText();
		givenScript(script("an empty ballroom", List.of(
				panel(PanelShot.WIDE, PanelAspect.WIDE, List.of(), "a ballroom", List.of(), null),
				panel(PanelShot.WIDE, PanelAspect.WIDE, List.of(), "a door", List.of(), null))));
		givenStyleAndSetting();
		givenBackground();
		when(imageClient.generateWith(eq(MODEL), contains("Panel: a"), anyList(), eq("16:9")))
				.thenThrow(new ImageGenerationException("Model stopped with IMAGE_SAFETY"));

		// when
		service.create(BOOK_ID, ComicRequest.builder().sceneId(SCENE_ID).build());

		// then
		var comic = comics.get(COMIC_ID);
		assertEquals(List.of(ComicStatus.FAILED, ImageStatus.READY,
						"All panels failed; first: ImageGenerationException: Model stopped with IMAGE_SAFETY"),
				List.of(comic.getStatus(), backgrounds.get(700L).getStatus(), comic.getErrorMessage()));
		assertEquals(List.of(ImageStatus.FAILED, ImageStatus.FAILED),
				images.values().stream().map(ComicPanelImage::getStatus).toList());
	}

	@Test
	void runComic_panelSaveFails_deletesStoredFile() {
		// given
		var service = service(Runnable::run);
		givenReadyBook();
		givenSceneAndText();
		givenScript(script("an empty ballroom", List.of(panel(PanelShot.WIDE, PanelAspect.WIDE, List.of(),
				"a ballroom", List.of(), null))));
		givenStyleAndSetting();
		givenBackground();
		when(imageClient.generateWith(eq(MODEL),
				contains("Panel: a ballroom"), anyList(), eq("16:9"))).thenReturn(image(PANEL_BYTES));
		when(imageStorage.store(BOOK_ID, "comic_100_p0_v1", PANEL_BYTES, "image/png"))
				.thenReturn("comic_100_p0_v1.png");
		failOnSave(ComicPanelImage.class, image -> image.getStatus() == ImageStatus.READY);

		// when
		service.create(BOOK_ID, ComicRequest.builder().sceneId(SCENE_ID).build());

		// then
		verify(imageStorage).delete(BOOK_ID, "comic_100_p0_v1.png");
		assertEquals(ComicStatus.FAILED, comics.get(COMIC_ID).getStatus());
	}

	@Test
	void runComic_lookDiffersFromPortrait_editsPortraitIntoSceneLookAndDrawsPanelsWithIt() {
		// given
		var service = service(Runnable::run);
		givenDarcyLookComic(new ComicScript.CastLook("Mr. Darcy", "a white nightshirt", " ", "a candle", true, false));
		givenDarcyPortrait();
		when(imageStorage.read(BOOK_ID, "char_5_1_0.png")).thenReturn(PORTRAIT_BYTES);
		when(imageClient.editWith(MODEL,
				ComicPrompts.costume(STYLE, NIGHTSHIRT), new SourceImage(PORTRAIT_BYTES, "image/png")))
				.thenReturn(image(LOOK_BYTES));
		givenLookImage();
		givenDarcyPanel(new Figure("A", "bows", 2, true, null, NIGHTSHIRT_LOOK), new SourceImage(LOOK_BYTES, "image/png"));

		// when
		service.create(BOOK_ID, ComicRequest.builder().sceneId(SCENE_ID).build());

		// then
		var look = looks.get(600L);
		assertEquals(List.of(1, 5L, "a white nightshirt", "a candle", 50L, ImageStatus.READY, "comic_100_look_5.png",
						MODEL, IMAGE_COST),
				List.of(looks.size(), look.getCharacterId(), look.getOutfit(), look.getProps(),
						look.getSourcePortraitId(), look.getStatus(), look.getFileName(), look.getModel(),
						look.getCostUsd()));
		assertNull(look.getFeatures());
		var comic = service.getComic(COMIC_ID);
		assertEquals(List.of(ComicStatus.READY, "window: left wall", CameraFacing.LEFT), List.of(comic.getStatus(),
				comic.getLocations().getFirst().getRoomLayout(), comic.getPanels().getFirst().getCameraFacing()));
		verify(comicRepository, times(3)).addUsage(COMIC_ID, 0, 0, BigDecimal.ZERO, IMAGE_COST);
	}

	@Test
	void runComic_lookChangesBody_drawsSceneLookFromText() {
		// given
		var service = service(Runnable::run);
		givenDarcyLookComic(new ComicScript.CastLook("Darcy", "", "a child with white hair", "", true, true));
		when(portraitService.ensurePortrait(5L, SCENE_START)).thenReturn(CompletableFuture.completedFuture(
				PortraitDto.builder().id(50L).status(PortraitStatus.READY).build()));
		var look = "Features: a child with white hair.";
		when(imageClient.generateWith(MODEL, ComicPrompts.lookFromText(STYLE, look))).thenReturn(image(LOOK_BYTES));
		givenLookImage();
		givenDarcyPanel(new Figure("A", "bows", 2, true, null,
				new SceneLook(null, "a child with white hair", null)), new SourceImage(LOOK_BYTES, "image/png"));

		// when
		service.create(BOOK_ID, ComicRequest.builder().sceneId(SCENE_ID).build());

		// then
		assertEquals(ImageStatus.READY, looks.get(600L).getStatus());
		verify(imageClient, never()).editWith(anyString(), anyString(), any(SourceImage.class));
	}

	@Test
	void runComic_lookImageFails_drawsPanelsWithPortraitAndLookAsText() {
		// given
		var service = service(Runnable::run);
		givenDarcyLookComic(new ComicScript.CastLook("Darcy", "a white nightshirt", "", "a candle", true, false));
		givenDarcyPortrait();
		when(imageStorage.read(BOOK_ID, "char_5_1_0.png")).thenReturn(PORTRAIT_BYTES);
		when(imageClient.editWith(MODEL,
				ComicPrompts.costume(STYLE, NIGHTSHIRT), new SourceImage(PORTRAIT_BYTES, "image/png")))
				.thenThrow(new ImageGenerationException("Prompt blocked: SAFETY"));
		givenDarcyPanel(new Figure("A", "bows", 2, false, null, NIGHTSHIRT_LOOK),
				new SourceImage(PORTRAIT_BYTES, "image/png"));

		// when
		service.create(BOOK_ID, ComicRequest.builder().sceneId(SCENE_ID).build());

		// then
		assertEquals(List.of(ImageStatus.FAILED, "ImageGenerationException: Prompt blocked: SAFETY",
				ComicStatus.READY), List.of(looks.get(600L).getStatus(), looks.get(600L).getErrorMessage(),
				comics.get(COMIC_ID).getStatus()));
	}

	@Test
	void runComic_lookWithoutPortraitOrMatchingReference_drawsNoLookImage() {
		// given
		var service = service(Runnable::run);
		givenDarcyLookComic(new ComicScript.CastLook("Darcy", "a white nightshirt", "", "a candle", true, false));
		when(portraitService.ensurePortrait(5L, SCENE_START)).thenThrow(new ConflictException("not ready"));
		when(subjectLoader.load(5L)).thenThrow(new IllegalStateException("db down"));
		givenDarcyPanel(new Figure("A", "bows", null, false, null, NIGHTSHIRT_LOOK));

		// when
		service.create(BOOK_ID, ComicRequest.builder().sceneId(SCENE_ID).build());

		// then
		assertNull(looks.get(600L).getStatus());
		verify(imageClient, never()).editWith(anyString(), anyString(), any(SourceImage.class));
	}

	@Test
	void runComic_leaveAndReturnWithReverseShot_drawsOnePlatePerViewAndAnchorsOnSameView() {
		// given
		var service = service(Runnable::run);
		givenReadyBook();
		givenSceneAndText();
		givenScript(new ComicScript(List.of(
				new ComicScript.Location("ballroom", "an empty ballroom", List.of("door: front wall")),
				new ComicScript.Location("corridor", "an empty corridor", List.of())), List.of(
				viewPanel(PanelShot.ESTABLISHING, PanelAspect.WIDE, 0, CameraFacing.BACK, "a ballroom"),
				viewPanel(PanelShot.WIDE, PanelAspect.WIDE, 0, CameraFacing.FRONT, "a door"),
				viewPanel(PanelShot.WIDE, PanelAspect.WIDE, 1, CameraFacing.BACK, "a corridor"),
				viewPanel(PanelShot.MEDIUM, PanelAspect.SQUARE, 0, CameraFacing.BACK, "the ballroom again")),
				List.of()));
		givenStyleAndSetting();
		var layout = "door: front wall";
		givenPlate(ComicPrompts.background(STYLE, SETTING, "Assembly rooms", TimeOfDay.EVENING, "an empty ballroom",
				layout, CameraFacing.BACK), List.of(), "comic_100_bg_0_back", BACKGROUND_BYTES);
		givenPlate(ComicPrompts.background(STYLE, SETTING, "corridor", TimeOfDay.EVENING, "an empty corridor", null,
				CameraFacing.BACK), List.of(), "comic_100_bg_1_back", CORRIDOR_BYTES);
		givenPlate(ComicPrompts.turnedBackground(STYLE, SETTING, "Assembly rooms", TimeOfDay.EVENING,
						"an empty ballroom", layout, CameraFacing.BACK, CameraFacing.FRONT),
				List.of(new SourceImage(BACKGROUND_BYTES, "image/png")), "comic_100_bg_0_front", FRONT_BYTES);
		givenViewPanel(0, new PanelInput(PanelShot.ESTABLISHING, "a ballroom", null, List.of(), 1, CameraFacing.BACK,
				null, layout, CameraFacing.BACK, SETTING, null), "16:9", BACKGROUND_BYTES);
		givenViewPanel(1, new PanelInput(PanelShot.WIDE, "a door", null, List.of(), 1, CameraFacing.FRONT, null,
				layout, CameraFacing.FRONT, SETTING, null), "16:9", FRONT_BYTES);
		givenViewPanel(2, new PanelInput(PanelShot.WIDE, "a corridor", null, List.of(), 1, CameraFacing.BACK, null,
				null, CameraFacing.BACK, SETTING, null), "16:9", CORRIDOR_BYTES);
		when(imageStorage.read(BOOK_ID, "comic_100_p0_v1.png")).thenReturn(PANEL_BYTES);
		givenViewPanel(3, new PanelInput(PanelShot.MEDIUM, "the ballroom again", null, List.of(), 1,
				CameraFacing.BACK, 2, layout, CameraFacing.BACK, SETTING, null), "1:1", BACKGROUND_BYTES, PANEL_BYTES);

		// when
		service.create(BOOK_ID, ComicRequest.builder().sceneId(SCENE_ID).build());

		// then
		var comic = service.getComic(COMIC_ID);
		assertEquals(List.of(readyBackground(700L, 0, CameraFacing.BACK, null),
				readyBackground(701L, 1, CameraFacing.BACK, null),
				readyBackground(702L, 0, CameraFacing.FRONT, 700L)), comic.getBackgrounds());
		assertEquals(List.of(700L, 702L, 701L, 700L), comic.getPanels().stream().map(ComicPanelDto::getBackgroundId)
				.toList());
		assertEquals(List.of(ComicStatus.READY, 4L), List.of(comic.getStatus(), images.values().stream()
				.filter(image -> image.getStatus() == ImageStatus.READY).count()));
	}

	@Test
	void regeneratePanel_sameSide_usesNewestReadyAnchorOfItsView() {
		// given
		var service = service(Runnable::run);
		var second = givenSecondPanel(null, 700L);
		givenReadyBook();
		when(styleRepository.findById(1L)).thenReturn(Optional.of(style()));
		when(imageStorage.read(BOOK_ID, "comic_100_bg.png")).thenReturn(BACKGROUND_BYTES);
		when(imageStorage.read(BOOK_ID, "comic_100_p0_v1.png")).thenReturn(PANEL_BYTES);
		when(imageClient.generateWith(MODEL,
				ComicPrompts.panel(STYLE, new PanelInput(PanelShot.WIDE, "a door", null, List.of(),
						1, CameraFacing.BACK, 2, "door: front wall", null, null, null)),
				List.of(new SourceImage(BACKGROUND_BYTES, "image/png"), new SourceImage(PANEL_BYTES, "image/png")),
				"16:9")).thenReturn(image(PANEL_BYTES));
		when(imageStorage.store(BOOK_ID, "comic_100_p1_v1", PANEL_BYTES, "image/png"))
				.thenReturn("comic_100_p1_v1.png");

		// when
		service.regeneratePanel(second.getId(), null);

		// then
		assertEquals(ImageStatus.READY, images.get(500L).getStatus());
	}

	@Test
	void regeneratePanel_reverseShot_usesItsFrontPlateAndNoBackAnchor() {
		// given
		var service = service(Runnable::run);
		var second = givenSecondPanel(CameraFacing.FRONT, 701L);
		backgrounds.put(701L, ComicBackground.builder().id(701L).comicId(COMIC_ID).bookId(BOOK_ID).locationIndex(0)
				.facing(CameraFacing.FRONT).sourceBackgroundId(700L).status(ImageStatus.READY)
				.fileName("comic_100_bg_0_front.png").mimeType("image/png").build());
		givenReadyBook();
		when(styleRepository.findById(1L)).thenReturn(Optional.of(style()));
		when(imageStorage.read(BOOK_ID, "comic_100_bg_0_front.png")).thenReturn(FRONT_BYTES);
		when(imageClient.generateWith(MODEL,
				ComicPrompts.panel(STYLE, new PanelInput(PanelShot.WIDE, "a door", null, List.of(),
						1, CameraFacing.FRONT, null, "door: front wall", CameraFacing.FRONT, null, null)),
				List.of(new SourceImage(FRONT_BYTES, "image/png")), "16:9")).thenReturn(image(PANEL_BYTES));
		when(imageStorage.store(BOOK_ID, "comic_100_p1_v1", PANEL_BYTES, "image/png"))
				.thenReturn("comic_100_p1_v1.png");

		// when
		service.regeneratePanel(second.getId(), null);

		// then
		assertEquals(ImageStatus.READY, images.get(500L).getStatus());
		verify(imageStorage, never()).read(BOOK_ID, "comic_100_p0_v1.png");
	}

	@Test
	void redraw_finishedComic_copiesScriptAndQueuesNewComic() {
		// given
		var service = service(queuedJobs::add);
		var source = givenRedrawSource();
		givenReadyBook();

		// when
		var actual = service.redraw(COMIC_ID, " " + PRO_MODEL + " ");

		// then
		assertEquals(ComicDto.builder().id(101L).bookId(BOOK_ID).sceneId(SCENE_ID).userPrompt("the insult")
				.status(ComicStatus.PENDING).scriptModel(SCRIPT_MODEL).imageModel(PRO_MODEL).sourceComicId(COMIC_ID)
				.backgrounds(List.of()).costUsd(BigDecimal.ZERO).imageCostUsd(BigDecimal.ZERO).build(),
				actual);
		var panel = panels.get(201L);
		assertEquals(List.of(101L, 0, PanelShot.WIDE, "a ballroom", CameraFacing.LEFT, "He bowed."),
				List.of(panel.getComicId(), panel.getPanelIndex(), panel.getShot(), panel.getComposition(),
						panel.getCameraFacing(), panel.getNarration()));
		var location = locations.get(801L);
		assertEquals(List.of(101L, 0, "an empty ballroom", "window: left wall"), List.of(location.getComicId(),
				location.getLocationIndex(), location.getDescription(), location.getRoomLayout()));
		var figure = figures.get(301L);
		assertEquals(List.of(201L, "A", "Stranger", "bows", "a tall soldier"), List.of(figure.getPanelId(),
				figure.getLabel(), figure.getName(), figure.getPose(), figure.getDescription()));
		assertEquals(List.of(201L, "Bah!", "grumbles"), List.of(lines.get(401L).getPanelId(),
				lines.get(401L).getText(), lines.get(401L).getDelivery()));
		var look = looks.get(601L);
		assertEquals(List.of(101L, 5L, "a nightshirt", true), List.of(look.getComicId(), look.getCharacterId(),
				look.getOutfit(), look.isDiffersFromReference()));
		assertNull(look.getStatus());
		assertEquals(1, queuedJobs.size());
		assertEquals(ComicStatus.READY, source.getStatus());
	}

	@Test
	void redraw_runs_drawsCopyWithChosenModelAndItsPrice() {
		// given
		var service = service(Runnable::run);
		givenRedrawSource();
		givenReadyBook();
		when(sceneLoader.load(SCENE_ID)).thenReturn(SCENE);
		givenStyleAndSetting();
		when(imageClient.generateWith(PRO_MODEL, backgroundPrompt("window: left wall", CameraFacing.LEFT), List.of(),
				"16:9")).thenReturn(image(BACKGROUND_BYTES));
		when(imageStorage.store(BOOK_ID, "comic_101_bg_0_left", BACKGROUND_BYTES, "image/png"))
				.thenReturn("comic_101_bg_0_left.png");
		when(imageStorage.read(BOOK_ID, "comic_101_bg_0_left.png")).thenReturn(BACKGROUND_BYTES);
		when(imageClient.generateWith(PRO_MODEL, ComicPrompts.panel(STYLE, new PanelInput(PanelShot.WIDE,
						"a ballroom", null, List.of(new Figure("A", "bows", null, false, "a tall soldier", null)), 1,
						CameraFacing.LEFT, null, "window: left wall", CameraFacing.LEFT, SETTING, null)),
				List.of(new SourceImage(BACKGROUND_BYTES, "image/png")), "16:9")).thenReturn(image(PANEL_BYTES));
		when(imageStorage.store(BOOK_ID, "comic_101_p0_v1", PANEL_BYTES, "image/png"))
				.thenReturn("comic_101_p0_v1.png");

		// when
		service.redraw(COMIC_ID, PRO_MODEL);

		// then
		var image = images.get(500L);
		assertEquals(List.of(ComicStatus.READY, PRO_MODEL, PRO_IMAGE_COST), List.of(comics.get(101L).getStatus(),
				image.getModel(), image.getCostUsd()));
		verify(comicRepository, times(2)).addUsage(101L, 0, 0, BigDecimal.ZERO, PRO_IMAGE_COST);
		verify(scriptClient, never()).write(any());
	}

	@Test
	void redraw_unknownModel_shouldThrowException() {
		// given
		var service = service(queuedJobs::add);
		givenRedrawSource();
		givenReadyBook();

		// when
		var exception = assertThrows(InvalidRequestException.class, () -> service.redraw(COMIC_ID, "dall-e"));

		// then
		assertEquals("Image model dall-e is not configured; use one of [" + MODEL + ", " + PRO_MODEL + "]",
				exception.getMessage());
		assertEquals(1, comics.size());
	}

	@Test
	void redraw_comicStillDrawing_shouldThrowException() {
		// given
		var service = service(queuedJobs::add);
		givenFinishedComic(ComicStatus.DRAWING_PANELS);
		givenReadyBook();

		// when / then
		assertThrows(ConflictException.class, () -> service.redraw(COMIC_ID, null));
		assertTrue(queuedJobs.isEmpty());
	}

	@Test
	void redraw_comicWithoutPanels_shouldThrowException() {
		// given
		var service = service(queuedJobs::add);
		givenFinishedComic(ComicStatus.FAILED);
		givenReadyBook();

		// when / then
		assertThrows(ConflictException.class, () -> service.redraw(COMIC_ID, null));
	}

	@Test
	void regeneratePanel_finishedComic_queuesNextVersionWithChange() {
		// given
		var service = service(queuedJobs::add);
		var comic = givenFinishedComic(ComicStatus.READY);
		var panel = givenPanel(comic);
		images.put(499L, ComicPanelImage.builder().id(499L).panelId(panel.getId()).comicId(COMIC_ID).bookId(BOOK_ID)
				.version(1).status(ImageStatus.READY).build());
		givenReadyBook();
		when(styleRepository.findById(1L)).thenReturn(Optional.of(style()));
		when(settingRepository.findById(BOOK_ID)).thenReturn(Optional.empty());
		when(imageStorage.read(BOOK_ID, "comic_100_bg.png")).thenReturn(BACKGROUND_BYTES);
		when(imageClient.generateWith(MODEL,
				ComicPrompts.panel(STYLE, new PanelInput(PanelShot.WIDE, "a ballroom", null,
						List.of(), 1, CameraFacing.BACK, null, null, null, null, "make it rain")),
				List.of(new SourceImage(BACKGROUND_BYTES, "image/png")),
				"16:9")).thenReturn(image(PANEL_BYTES));
		when(imageStorage.store(BOOK_ID, "comic_100_p0_v2", PANEL_BYTES, "image/png"))
				.thenReturn("comic_100_p0_v2.png");

		// when
		var actual = service.regeneratePanel(panel.getId(), " make it rain ");
		runQueuedJobs();

		// then
		assertEquals(ComicPanelImageDto.builder().id(500L).panelId(panel.getId()).version(2)
				.status(ImageStatus.PENDING).userPrompt("make it rain").costUsd(BigDecimal.ZERO).attempts(1).build(),
				actual);
		var image = images.get(500L);
		assertEquals(List.of(ImageStatus.READY, "comic_100_p0_v2.png", IMAGE_COST),
				List.of(image.getStatus(), image.getFileName(), image.getCostUsd()));
	}

	@Test
	void regeneratePanel_failedComicSucceeds_marksComicReady() {
		// given
		var service = service(Runnable::run);
		var comic = givenFinishedComic(ComicStatus.FAILED);
		comic.setErrorMessage("All panels failed");
		var panel = givenPanel(comic);
		givenReadyBook();
		when(styleRepository.findById(1L)).thenReturn(Optional.of(style()));
		when(imageStorage.read(BOOK_ID, "comic_100_bg.png")).thenReturn(BACKGROUND_BYTES);
		when(imageClient.generateWith(eq(MODEL),
				contains("Panel: a ballroom"), anyList(), eq("16:9"))).thenReturn(image(PANEL_BYTES));
		when(imageStorage.store(BOOK_ID, "comic_100_p0_v1", PANEL_BYTES, "image/png"))
				.thenReturn("comic_100_p0_v1.png");

		// when
		service.regeneratePanel(panel.getId(), null);

		// then
		assertEquals(ComicStatus.READY, comic.getStatus());
		assertNull(comic.getErrorMessage());
		assertNull(images.get(500L).getUserPrompt());
	}

	@Test
	void regeneratePanel_bandedImage_drawsAgainAndKeepsSecondWithBothCostsAndBubbleArea() {
		// given
		var service = service(Runnable::run);
		var panel = givenFinishedPanel();
		var banded = png(TestImages.fill(TestImages.noise(240, 240), 0, 0, 240, 48, new java.awt.Color(46, 48, 47)));
		var clean = png(TestImages.fill(TestImages.noise(240, 240), 0, 0, 120, 60, new java.awt.Color(150, 170, 150)));
		when(imageClient.generateWith(MODEL,
				ballroomPrompt(), List.of(new SourceImage(BACKGROUND_BYTES, "image/png")), "16:9"))
				.thenReturn(image(banded), image(clean));
		when(imageStorage.store(BOOK_ID, "comic_100_p0_v1", clean, "image/png")).thenReturn("comic_100_p0_v1.png");

		// when
		service.regeneratePanel(panel.getId(), null);

		// then
		var expected = ComicPanelImageDto.builder().id(500L).panelId(panel.getId()).version(1)
				.status(ImageStatus.READY).model(MODEL).costUsd(new BigDecimal("0.060060")).attempts(1)
				.imageUrl("/api/panel-images/500")
				.bubbleArea(BubbleAreaDto.builder().x(0).y(0).width(0.5).height(0.25).build()).build();
		assertEquals(List.of(expected), service.getComic(COMIC_ID).getPanels().getFirst().getImages());
		verify(imageClient, times(2)).generateWith(MODEL, ballroomPrompt(), List.of(new SourceImage(BACKGROUND_BYTES,
				"image/png")), "16:9");
	}

	@Test
	void regeneratePanel_framedTwice_keepsSecondImage() {
		// given
		var service = service(Runnable::run);
		var panel = givenFinishedPanel();
		var first = png(TestImages.fill(TestImages.noise(240, 240), 0, 0, 240, 48, java.awt.Color.GRAY));
		var second = png(TestImages.fill(TestImages.noise(240, 240), 0, 0, 240, 60, java.awt.Color.DARK_GRAY));
		when(imageClient.generateWith(MODEL,
				ballroomPrompt(), List.of(new SourceImage(BACKGROUND_BYTES, "image/png")), "16:9"))
				.thenReturn(image(first), image(second));
		when(imageStorage.store(BOOK_ID, "comic_100_p0_v1", second, "image/png")).thenReturn("comic_100_p0_v1.png");

		// when
		service.regeneratePanel(panel.getId(), null);

		// then
		assertEquals(List.of(ImageStatus.READY, "comic_100_p0_v1.png", new BigDecimal("0.060060")),
				List.of(images.get(500L).getStatus(), images.get(500L).getFileName(), images.get(500L).getCostUsd()));
	}

	@Test
	void regeneratePanel_thinFrame_storesCroppedImageFromOneCall() {
		// given
		var service = service(Runnable::run);
		var panel = givenFinishedPanel();
		when(imageClient.generateWith(MODEL,
				ballroomPrompt(), List.of(new SourceImage(BACKGROUND_BYTES, "image/png")), "16:9"))
				.thenReturn(image(png(TestImages.framed(400, 300, 8, 3))));
		var stored = ArgumentCaptor.forClass(byte[].class);
		when(imageStorage.store(eq(BOOK_ID), eq("comic_100_p0_v1"), stored.capture(), eq("image/png")))
				.thenReturn("comic_100_p0_v1.png");

		// when
		service.regeneratePanel(panel.getId(), null);

		// then
		var cropped = TestImages.read(stored.getValue());
		assertEquals(List.of(365, 274, IMAGE_COST), List.of(cropped.getWidth(), cropped.getHeight(),
				images.get(500L).getCostUsd()));
		verify(imageClient).generateWith(MODEL,
				ballroomPrompt(), List.of(new SourceImage(BACKGROUND_BYTES, "image/png")),
				"16:9");
	}

	@Test
	void regeneratePanel_reviewEnabled_keepsLoopsDrawingWithScoreAndAttempts() {
		// given
		var service = service(Runnable::run, true);
		var panel = givenFinishedPanel();
		var input = new PanelInput(PanelShot.WIDE, "a ballroom", null, List.of(), 1, CameraFacing.BACK, null, null,
				null, null, null);
		var references = List.of(new SourceImage(BACKGROUND_BYTES, "image/png"));
		var request = new PanelReviewLoop.Request(500L, COMIC_ID, BOOK_ID, STYLE, input, ballroomPrompt(),
				references, new ComicProperties.ImageModel(MODEL, new ImageProperties.Pricing(new BigDecimal("0.30"),
				new BigDecimal("30.00"))), "comicId=100, panel=0, imageId=500");
		var drawer = ArgumentCaptor.forClass(PanelReviewLoop.PanelDrawer.class);
		when(reviewLoop.draw(eq(request), drawer.capture()))
				.thenReturn(new PanelReviewLoop.Drawn(new GeneratedImage(PANEL_BYTES, "image/png", 300, 3000), 85, 3));
		when(imageStorage.store(BOOK_ID, "comic_100_p0_v1", PANEL_BYTES, "image/png"))
				.thenReturn("comic_100_p0_v1.png");
		var fixed = image(PANEL_BYTES);
		when(imageClient.generateWith(MODEL, "fix it", references, "16:9")).thenReturn(fixed);

		// when
		service.regeneratePanel(panel.getId(), null);

		// then
		assertEquals(List.of(ComicPanelImageDto.builder().id(500L).panelId(panel.getId()).version(1)
				.status(ImageStatus.READY).model(MODEL).costUsd(new BigDecimal("0.090090")).reviewScore(85)
				.attempts(3).imageUrl("/api/panel-images/500").build()),
				service.getComic(COMIC_ID).getPanels().getFirst().getImages());
		assertSame(fixed, drawer.getValue().draw("fix it", references));
	}

	@Test
	void regeneratePanel_comicStillGenerating_shouldThrowException() {
		// given
		var service = service(queuedJobs::add);
		var comic = givenFinishedComic(ComicStatus.DRAWING_PANELS);
		var panel = givenPanel(comic);
		givenReadyBook();

		// when / then
		assertThrows(ConflictException.class, () -> service.regeneratePanel(panel.getId(), null));
		assertTrue(images.isEmpty());
	}

	@Test
	void regeneratePanel_unknownPanel_shouldThrowException() {
		// given
		var service = service(queuedJobs::add);

		// when / then
		assertThrows(ResourceNotFoundException.class, () -> service.regeneratePanel(999L, null));
	}

	@Test
	void getComics_listsWithoutPanels() {
		// given
		var service = service(queuedJobs::add);
		var comic = givenFinishedComic(ComicStatus.READY);
		when(bookRepository.existsById(BOOK_ID)).thenReturn(true);
		when(comicRepository.findAllByBookIdOrderByCreatedAtDesc(BOOK_ID)).thenReturn(List.of(comic));

		// when
		var actual = service.getComics(BOOK_ID);

		// then
		assertEquals(1, actual.size());
		assertNull(actual.getFirst().getPanels());
		assertEquals("/api/comics/100/background", actual.getFirst().getBackgroundUrl());
	}

	@Test
	void getComics_unknownBook_shouldThrowException() {
		// given
		var service = service(queuedJobs::add);
		when(bookRepository.existsById(BOOK_ID)).thenReturn(false);

		// when / then
		assertThrows(ResourceNotFoundException.class, () -> service.getComics(BOOK_ID));
	}

	@Test
	void delete_removesComicAndPublishesEvent() {
		// given
		var service = service(queuedJobs::add);
		var comic = givenFinishedComic(ComicStatus.READY);

		// when
		service.delete(COMIC_ID);

		// then
		verify(comicRepository).delete(comic);
		verify(eventPublisher).publishEvent(new ComicDeletedEvent(BOOK_ID, COMIC_ID));
	}

	@Test
	void getBackground_ready_returnsStoredBytes() {
		// given
		var service = service(queuedJobs::add);
		givenFinishedComic(ComicStatus.READY);
		when(imageStorage.read(BOOK_ID, "comic_100_bg.png")).thenReturn(BACKGROUND_BYTES);

		// when
		var actual = service.getBackground(COMIC_ID);

		// then
		assertEquals(new ComicImage(BACKGROUND_BYTES, "image/png"), actual);
	}

	@Test
	void getBackground_notReady_shouldThrowException() {
		// given
		var service = service(queuedJobs::add);
		givenFinishedComic(ComicStatus.FAILED);
		backgrounds.get(700L).setStatus(ImageStatus.FAILED);

		// when / then
		assertThrows(ResourceNotFoundException.class, () -> service.getBackground(COMIC_ID));
	}

	@Test
	void getBackgroundImage_readyAndNotReady() {
		// given
		var service = service(queuedJobs::add);
		givenFinishedComic(ComicStatus.READY);
		backgrounds.put(701L, ComicBackground.builder().id(701L).comicId(COMIC_ID).bookId(BOOK_ID)
				.facing(CameraFacing.FRONT).status(ImageStatus.FAILED).build());
		when(imageStorage.read(BOOK_ID, "comic_100_bg.png")).thenReturn(BACKGROUND_BYTES);

		// when
		var actual = service.getBackgroundImage(700L);

		// then
		assertEquals(new ComicImage(BACKGROUND_BYTES, "image/png"), actual);
		assertThrows(ResourceNotFoundException.class, () -> service.getBackgroundImage(701L));
	}

	@Test
	void getPanelImage_readyAndNotReady() {
		// given
		var service = service(queuedJobs::add);
		images.put(500L, ComicPanelImage.builder().id(500L).bookId(BOOK_ID).status(ImageStatus.READY)
				.fileName("comic_100_p0_v1.png").mimeType("image/webp").build());
		images.put(501L, ComicPanelImage.builder().id(501L).bookId(BOOK_ID).status(ImageStatus.FAILED).build());
		when(imageStorage.read(BOOK_ID, "comic_100_p0_v1.png")).thenReturn(PANEL_BYTES);

		// when
		var actual = service.getPanelImage(500L);

		// then
		assertEquals(new ComicImage(PANEL_BYTES, "image/webp"), actual);
		assertThrows(ResourceNotFoundException.class, () -> service.getPanelImage(501L));
	}

	@Test
	void saveBubbles_everyLine_storesTrimmedBubblesInLineOrderAndReturnsThem() {
		// given
		var service = service(Runnable::run);
		var image = givenLetterableImage(true);
		var second = bubble(1, "  Not handsome enough.  ", null);
		var first = bubble(0, "She is tolerable.", 0.2);

		// when
		var result = service.saveBubbles(image.getId(), List.of(second, first));

		// then
		var stored = List.of(
				new LetteringItem(0, "She is tolerable.", 0.1, 0.05, 0.4, 0.2, 0.3, 0.6, 1.5),
				new LetteringItem(1, "Not handsome enough.", 0.1, 0.05, 0.4, null, 0.3, 0.6, 1.5));
		assertEquals(stored, images.get(image.getId()).getLettering());
		var expected = List.of(bubble(0, "She is tolerable.", 0.2), bubble(1, "Not handsome enough.", null));
		assertEquals(expected, result.getBubbles());
		assertNull(result.getCaptions());
		assertEquals(expected, service.getComic(COMIC_ID).getPanels().getFirst().getImages().getFirst().getBubbles());
	}

	@Test
	void saveBubbles_imageWithoutBubbleArea_shouldThrowException() {
		// given
		var service = service(Runnable::run);
		var image = givenLetterableImage(false);
		var bubbles = List.of(bubble(0, "a", null), bubble(1, "b", null));

		// when / then
		assertThrows(InvalidRequestException.class, () -> service.saveBubbles(image.getId(), bubbles));
		assertNull(images.get(image.getId()).getLettering());
	}

	@ParameterizedTest
	@MethodSource("mismatchedLineIndexes")
	void saveBubbles_linesNotCoveredOnce_shouldThrowException(List<Integer> lineIndexes) {
		// given
		var service = service(Runnable::run);
		var image = givenLetterableImage(true);
		var bubbles = lineIndexes.stream().map(lineIndex -> bubble(lineIndex, "line", null)).toList();

		// when / then
		assertThrows(InvalidRequestException.class, () -> service.saveBubbles(image.getId(), bubbles));
		assertNull(images.get(image.getId()).getLettering());
	}

	static List<List<Integer>> mismatchedLineIndexes() {
		return List.of(List.of(0), List.of(0, 1, 2), List.of(0, 0), List.of(0, 0, 1), List.of());
	}

	@ParameterizedTest
	@EnumSource(value = ImageStatus.class, names = "READY", mode = EnumSource.Mode.EXCLUDE)
	void saveBubbles_imageNotReady_shouldThrowException(ImageStatus status) {
		// given
		var service = service(Runnable::run);
		var image = givenLetterableImage(true);
		image.setStatus(status);
		var bubbles = List.of(bubble(0, "a", null), bubble(1, "b", null));

		// when / then
		assertThrows(ConflictException.class, () -> service.saveBubbles(image.getId(), bubbles));
	}

	@Test
	void saveBubbles_unknownImage_shouldThrowException() {
		// given
		var service = service(Runnable::run);
		var bubbles = List.of(bubble(0, "a", null));

		// when / then
		assertThrows(ResourceNotFoundException.class, () -> service.saveBubbles(999L, bubbles));
	}

	@Test
	void saveCaptions_everyLine_storesTrimmedTextWithoutGeometry() {
		// given
		var service = service(Runnable::run);
		var image = givenLetterableImage(false);
		var captions = List.of(CaptionDto.builder().lineIndex(1).text(" Not handsome. ").build(),
				CaptionDto.builder().lineIndex(0).text("Tolerable.").build());

		// when
		var result = service.saveCaptions(image.getId(), captions);

		// then
		assertEquals(List.of(LetteringItem.caption(0, "Tolerable."), LetteringItem.caption(1, "Not handsome.")),
				images.get(image.getId()).getLettering());
		var expected = List.of(CaptionDto.builder().lineIndex(0).text("Tolerable.").build(),
				CaptionDto.builder().lineIndex(1).text("Not handsome.").build());
		assertEquals(expected, result.getCaptions());
		assertNull(result.getBubbles());
		assertEquals(expected, service.getComic(COMIC_ID).getPanels().getFirst().getImages().getFirst().getCaptions());
	}

	@Test
	void saveCaptions_imageWithBubbleArea_shouldThrowException() {
		// given
		var service = service(Runnable::run);
		var image = givenLetterableImage(true);
		var captions = List.of(CaptionDto.builder().lineIndex(0).text("a").build(),
				CaptionDto.builder().lineIndex(1).text("b").build());

		// when / then
		assertThrows(InvalidRequestException.class, () -> service.saveCaptions(image.getId(), captions));
	}

	@Test
	void saveCaptions_imageNotReady_shouldThrowException() {
		// given
		var service = service(Runnable::run);
		var image = givenLetterableImage(false);
		image.setStatus(ImageStatus.GENERATING);
		var captions = List.of(CaptionDto.builder().lineIndex(0).text("a").build(),
				CaptionDto.builder().lineIndex(1).text("b").build());

		// when / then
		assertThrows(ConflictException.class, () -> service.saveCaptions(image.getId(), captions));
	}

	@Test
	void resetLettering_editedImage_clearsItSoTheComicShowsNone() {
		// given
		var service = service(Runnable::run);
		var image = givenLetterableImage(true);
		image.setLettering(List.of(new LetteringItem(0, "a", 0.1, 0.1, 0.4, null, 0.2, 0.6, 1.0)));

		// when
		service.resetLettering(image.getId());

		// then
		assertNull(images.get(image.getId()).getLettering());
		verify(panelImageRepository).save(image);
		var shown = service.getComic(COMIC_ID).getPanels().getFirst().getImages().getFirst();
		assertNull(shown.getBubbles());
		assertNull(shown.getCaptions());
	}

	@Test
	void resetLettering_neverEdited_savesNothing() {
		// given
		var service = service(Runnable::run);
		var image = givenLetterableImage(true);

		// when
		service.resetLettering(image.getId());

		// then
		verify(panelImageRepository, never()).save(any());
	}

	@Test
	void resetLettering_unknownImage_shouldThrowException() {
		// given
		var service = service(Runnable::run);

		// when / then
		assertThrows(ResourceNotFoundException.class, () -> service.resetLettering(999L));
	}

	@Test
	void create_archivedBook_shouldThrowException() {
		// given
		var service = service(queuedJobs::add);
		givenArchivedBook();
		var request = ComicRequest.builder().sceneId(SCENE_ID).build();

		// when / then
		assertThrows(ConflictException.class, () -> service.create(BOOK_ID, request));
		assertTrue(queuedJobs.isEmpty());
	}

	@Test
	void redraw_archivedBook_shouldThrowException() {
		// given
		var service = service(queuedJobs::add);
		givenArchivedBook();
		givenRedrawSource();

		// when / then
		assertThrows(ConflictException.class, () -> service.redraw(COMIC_ID, null));
		assertTrue(queuedJobs.isEmpty());
	}

	@Test
	void regeneratePanel_archivedBook_shouldThrowException() {
		// given
		var service = service(queuedJobs::add);
		givenArchivedBook();
		var panel = givenPanel(givenFinishedComic(ComicStatus.READY));

		// when / then
		assertThrows(ConflictException.class, () -> service.regeneratePanel(panel.getId(), null));
		assertTrue(queuedJobs.isEmpty());
	}

	@Test
	void delete_archivedBook_shouldThrowException() {
		// given
		var service = service(queuedJobs::add);
		givenArchivedBook();
		givenFinishedComic(ComicStatus.READY);

		// when / then
		assertThrows(ConflictException.class, () -> service.delete(COMIC_ID));
		verify(comicRepository, never()).delete(any());
	}

	@Test
	void saveBubbles_archivedBook_shouldThrowException() {
		// given
		var service = service(queuedJobs::add);
		givenArchivedBook();
		var image = givenLetterableImage(true);
		var bubbles = List.of(bubble(0, "a", null), bubble(1, "b", null));

		// when / then
		assertThrows(ConflictException.class, () -> service.saveBubbles(image.getId(), bubbles));
		verify(panelImageRepository, never()).save(any());
	}

	@Test
	void saveCaptions_archivedBook_shouldThrowException() {
		// given
		var service = service(queuedJobs::add);
		givenArchivedBook();
		var image = givenLetterableImage(false);
		var captions = List.of(CaptionDto.builder().lineIndex(0).text("a").build(),
				CaptionDto.builder().lineIndex(1).text("b").build());

		// when / then
		assertThrows(ConflictException.class, () -> service.saveCaptions(image.getId(), captions));
		verify(panelImageRepository, never()).save(any());
	}

	@Test
	void resetLettering_archivedBook_shouldThrowException() {
		// given
		var service = service(queuedJobs::add);
		givenArchivedBook();
		var image = givenLetterableImage(true);
		image.setLettering(List.of(new LetteringItem(0, "a", 0.1, 0.1, 0.4, null, 0.2, 0.6, 1.0)));

		// when / then
		assertThrows(ConflictException.class, () -> service.resetLettering(image.getId()));
		verify(panelImageRepository, never()).save(any());
	}

	/**
	 * A finished comic with one panel of two dialog lines (0 and 1) and its READY image 510, with or without a
	 * bubble area.
	 */
	private ComicPanelImage givenLetterableImage(boolean bubbleArea) {
		var panel = givenPanel(givenFinishedComic(ComicStatus.READY));
		lines.put(400L, ComicPanelLine.builder().id(400L).panelId(panel.getId()).lineIndex(0).text("Tolerable.")
				.build());
		lines.put(401L, ComicPanelLine.builder().id(401L).panelId(panel.getId()).lineIndex(1).text("Not handsome.")
				.build());
		var image = ComicPanelImage.builder().id(510L).panelId(panel.getId()).comicId(COMIC_ID).bookId(BOOK_ID)
				.version(1).status(ImageStatus.READY).fileName("comic_100_p0_v1.png").mimeType("image/png");
		if (bubbleArea) {
			image.bubbleX(0.0).bubbleY(0.0).bubbleWidth(0.5).bubbleHeight(0.25);
		}
		var built = image.build();
		images.put(built.getId(), built);
		return built;
	}

	private static BubbleDto bubble(int lineIndex, String text, Double height) {
		return BubbleDto.builder().lineIndex(lineIndex).text(text).x(0.1).y(0.05).width(0.4).height(height).tailX(0.3)
				.tailY(0.6).seed(1.5).build();
	}

	private void givenArchivedBook() {
		doThrow(new ConflictException("Book 1 is archived")).when(archivedBookGuard).requireNotArchived(BOOK_ID);
	}

	private ComicServiceImpl service(Executor executor) {
		return service(executor, false);
	}

	/**
	 * @param review whether panels go through the check-and-repair loop
	 */
	private ComicServiceImpl service(Executor executor, boolean review) {
		var pricing = new AnthropicProperties.Pricing(new BigDecimal("1.00"), new BigDecimal("5.00"), 100_000,
				new BigDecimal("1.00"), new BigDecimal("5.00"));
		var anthropic = new AnthropicProperties("key", "https://api.anthropic.com", "claude-haiku-5-5", 32000,
				new AnthropicProperties.Effort("medium", "low"), Duration.ofMinutes(1), 0, pricing);
		var comic = new ComicProperties(SCRIPT_MODEL, "medium", "medium", new AnthropicProperties.Pricing(
				new BigDecimal("2.00"), new BigDecimal("10.00"), 1_000_000, new BigDecimal("2.00"),
				new BigDecimal("10.00")), 1500, 1, 4, new ComicProperties.Image(MODEL, List.of(
				new ComicProperties.ImageModel(MODEL, new ImageProperties.Pricing(new BigDecimal("0.30"),
						new BigDecimal("30.00"))),
				new ComicProperties.ImageModel(PRO_MODEL, new ImageProperties.Pricing(new BigDecimal("2.00"),
						new BigDecimal("120.00"))))), new ComicProperties.ScriptReview(true, "claude-sonnet-5-5", "low",
				pricing, 2), new ComicProperties.Review(review, "claude-sonnet-5-5", "low",
				pricing, 3, 80, BigDecimal.ZERO));
		return new ComicServiceImpl(comicRepository, panelRepository, panelCharacterRepository, lineRepository,
				panelImageRepository, lookRepository, locationRepository, backgroundRepository, bookRepository, contentRepository, portraitRepository,
				styleRepository, settingRepository, sceneLoader, subjectLoader, selectionClient, scriptClient,
				imageClient, portraitService,
				imageStorage, new QuoteLocator(), new FrameDetector(), new QuietRegionFinder(),
				scriptReviewLoop, reviewLoop,
				new CostCalculator(anthropic), archivedBookGuard, comic, eventPublisher,
				executor, executor);
	}

	/**
	 * The fake rows answer whatever id the service asks for, so these stubs match any argument and are lenient: not
	 * every test touches every query.
	 */
	private void givenRows() {
		stubSave(comicRepository, Comic.class, comics, Comic::getId, Comic::setId, 100);
		stubSave(panelRepository, ComicPanel.class, panels, ComicPanel::getId, ComicPanel::setId, 200);
		stubSave(panelImageRepository, ComicPanelImage.class, images, ComicPanelImage::getId, ComicPanelImage::setId,
				500);
		stubSaveAll(panelCharacterRepository, figures, ComicPanelCharacter::getId, ComicPanelCharacter::setId, 300);
		stubSaveAll(lineRepository, lines, ComicPanelLine::getId, ComicPanelLine::setId, 400);
		stubSave(lookRepository, ComicCharacterLook.class, looks, ComicCharacterLook::getId, ComicCharacterLook::setId,
				600);
		stubSaveAll(lookRepository, looks, ComicCharacterLook::getId, ComicCharacterLook::setId, 600);
		stubSaveAll(panelRepository, panels, ComicPanel::getId, ComicPanel::setId, 200);
		stubSave(backgroundRepository, ComicBackground.class, backgrounds, ComicBackground::getId,
				ComicBackground::setId, 700);
		stubSaveAll(locationRepository, locations, ComicLocation::getId, ComicLocation::setId, 800);
		lenient().when(backgroundRepository.findById(anyLong()))
				.thenAnswer(invocation -> Optional.ofNullable(backgrounds.get(invocation.<Long>getArgument(0))));
		lenient().when(backgroundRepository.findAllByComicIdInOrderByIdAsc(anyCollection()))
				.thenAnswer(invocation -> backgrounds.values().stream()
						.filter(background -> invocation.<Collection<Long>>getArgument(0)
								.contains(background.getComicId()))
						.sorted(Comparator.comparing(ComicBackground::getId)).toList());
		lenient().when(locationRepository.findAllByComicIdOrderByLocationIndex(anyLong()))
				.thenAnswer(invocation -> locations.values().stream()
						.filter(location -> location.getComicId().equals(invocation.getArgument(0)))
						.sorted(Comparator.comparingInt(ComicLocation::getLocationIndex)).toList());
		lenient().when(lookRepository.findById(anyLong()))
				.thenAnswer(invocation -> Optional.ofNullable(looks.get(invocation.<Long>getArgument(0))));
		lenient().when(lookRepository.findAllByComicId(anyLong())).thenAnswer(invocation -> looks.values().stream()
				.filter(look -> look.getComicId().equals(invocation.getArgument(0))).toList());
		lenient().when(panelImageRepository.findFirstByPanelIdAndStatusOrderByVersionDesc(anyLong(),
				any(ImageStatus.class))).thenAnswer(invocation -> images.values().stream()
				.filter(image -> image.getPanelId().equals(invocation.getArgument(0)))
				.filter(image -> image.getStatus() == invocation.getArgument(1))
				.max(Comparator.comparingInt(ComicPanelImage::getVersion)));
		lenient().when(comicRepository.findById(anyLong()))
				.thenAnswer(invocation -> Optional.ofNullable(comics.get(invocation.<Long>getArgument(0))));
		lenient().when(panelRepository.findById(anyLong()))
				.thenAnswer(invocation -> Optional.ofNullable(panels.get(invocation.<Long>getArgument(0))));
		lenient().when(panelImageRepository.findById(anyLong()))
				.thenAnswer(invocation -> Optional.ofNullable(images.get(invocation.<Long>getArgument(0))));
		lenient().when(panelRepository.findAllByComicIdOrderByPanelIndex(anyLong())).thenAnswer(invocation ->
				panels.values().stream().filter(panel -> panel.getComicId().equals(invocation.getArgument(0)))
						.sorted(Comparator.comparingInt(ComicPanel::getPanelIndex)).toList());
		lenient().when(panelCharacterRepository.findAllByPanelIdInOrderByPanelIdAscLabelAsc(anyCollection()))
				.thenAnswer(invocation -> figures.values().stream()
						.filter(figure -> invocation.<Collection<Long>>getArgument(0).contains(figure.getPanelId()))
						.sorted(Comparator.comparing(ComicPanelCharacter::getPanelId)
								.thenComparing(ComicPanelCharacter::getLabel)).toList());
		lenient().when(lineRepository.findAllByPanelIdInOrderByPanelIdAscLineIndexAsc(anyCollection()))
				.thenAnswer(invocation -> lines.values().stream()
						.filter(line -> invocation.<Collection<Long>>getArgument(0).contains(line.getPanelId()))
						.sorted(Comparator.comparing(ComicPanelLine::getPanelId)
								.thenComparingInt(ComicPanelLine::getLineIndex)).toList());
		lenient().when(panelImageRepository.findAllByComicIdOrderByPanelIdAscVersionAsc(anyLong()))
				.thenAnswer(invocation -> images.values().stream()
						.filter(image -> image.getComicId().equals(invocation.getArgument(0)))
						.sorted(Comparator.comparing(ComicPanelImage::getPanelId)
								.thenComparingInt(ComicPanelImage::getVersion)).toList());
		lenient().when(panelImageRepository.findFirstByPanelIdOrderByVersionDesc(anyLong()))
				.thenAnswer(invocation -> images.values().stream()
						.filter(image -> image.getPanelId().equals(invocation.getArgument(0)))
						.max(Comparator.comparingInt(ComicPanelImage::getVersion)));
		lenient().when(panelImageRepository.findAllById(anyIterable())).thenAnswer(invocation -> {
			var ids = new ArrayList<Long>();
			invocation.<Iterable<Long>>getArgument(0).forEach(ids::add);
			return ids.stream().map(images::get).filter(Objects::nonNull).toList();
		});
	}

	private final Map<Class<?>, java.util.function.Predicate<Object>> saveFailures = new HashMap<>();

	private <T> void failOnSave(Class<T> type, java.util.function.Predicate<T> condition) {
		saveFailures.put(type, value -> condition.test(type.cast(value)));
	}

	private <T> void stubSave(org.springframework.data.jpa.repository.JpaRepository<T, Long> repository,
							  Class<T> type, Map<Long, T> rows, java.util.function.Function<T, Long> getId,
							  java.util.function.BiConsumer<T, Long> setId, long firstId) {
		var nextId = new long[]{firstId};
		lenient().when(repository.save(any(type))).thenAnswer(invocation -> {
			var row = invocation.getArgument(0, type);
			var failure = saveFailures.get(type);
			if (failure != null && failure.test(row)) {
				throw new IllegalStateException("db down");
			}
			if (getId.apply(row) == null) {
				while (rows.containsKey(nextId[0])) {
					nextId[0]++;
				}
				setId.accept(row, nextId[0]++);
			}
			rows.put(getId.apply(row), row);
			return row;
		});
	}

	private <T> void stubSaveAll(org.springframework.data.jpa.repository.JpaRepository<T, Long> repository,
								 Map<Long, T> rows, java.util.function.Function<T, Long> getId,
								 java.util.function.BiConsumer<T, Long> setId, long firstId) {
		var nextId = new long[]{firstId};
		lenient().when(repository.saveAll(anyIterable())).thenAnswer(invocation -> {
			var saved = new ArrayList<T>();
			for (T row : invocation.<Iterable<T>>getArgument(0)) {
				if (getId.apply(row) == null) {
					while (rows.containsKey(nextId[0])) {
						nextId[0]++;
					}
					setId.accept(row, nextId[0]++);
				}
				rows.put(getId.apply(row), row);
				saved.add(row);
			}
			return saved;
		});
	}

	private void runQueuedJobs() {
		var jobs = List.copyOf(queuedJobs);
		queuedJobs.clear();
		jobs.forEach(Runnable::run);
	}

	private void givenReadyBook() {
		when(bookRepository.findById(BOOK_ID)).thenReturn(Optional.of(book));
	}

	private void givenSceneAndText() {
		when(sceneLoader.load(SCENE_ID)).thenReturn(SCENE);
		when(contentRepository.findExcerpt(BOOK_ID, SCENE_START, SCENE_END - SCENE_START)).thenReturn(SCENE_TEXT);
		when(contentRepository.findExcerpt(BOOK_ID, 0, SCENE_START)).thenReturn("Before.");
		when(contentRepository.findExcerpt(BOOK_ID, SCENE_END, 1500)).thenReturn("After.");
	}

	private void givenScript(ComicScript script) {
		givenScript(script, null, null);
	}

	private void givenScript(ComicScript script, String darcyLooks, String elizabethLooks) {
		givenReviewedScript(script, script, darcyLooks, elizabethLooks);
	}

	/**
	 * @param reviewed the script the review loop answers with
	 */
	private void givenReviewedScript(ComicScript script, ComicScript reviewed, String darcyLooks,
									 String elizabethLooks) {
		var input = scriptInput(darcyLooks, elizabethLooks);
		when(scriptClient.write(input)).thenReturn(new ExtractionResponse<>(script, SCRIPT_USAGE));
		when(scriptReviewLoop.improve(new ScriptReviewLoop.Request(COMIC_ID, BOOK_ID, input, script)))
				.thenReturn(reviewed);
		lenient().when(scriptClient.model()).thenReturn(SCRIPT_MODEL);
	}

	private void givenStyleAndSetting() {
		givenStyleAndSetting(true);
	}

	private void givenStyleAndSetting(boolean panelsDrawn) {
		when(styleRepository.findFirstByOrderByIdAsc()).thenReturn(Optional.of(style()));
		if (panelsDrawn) {
			when(styleRepository.findById(1L)).thenReturn(Optional.of(style()));
			when(settingRepository.findById(BOOK_ID)).thenReturn(Optional.of(BookSetting.builder().bookId(BOOK_ID)
					.promptLine(SETTING).build()));
		}
	}

	private void givenBackground() {
		givenBackground(null, CameraFacing.BACK);
	}

	private void givenBackground(String roomLayout, CameraFacing facing) {
		givenPlate(backgroundPrompt(roomLayout, facing), List.of(),
				"comic_100_bg_0_" + facing.name().toLowerCase(Locale.ROOT), BACKGROUND_BYTES);
	}

	/**
	 * Stubs one plate drawn from the prompt and references, stored under the base name and read back.
	 */
	private void givenPlate(String prompt, List<SourceImage> references, String baseName, byte[] bytes) {
		when(imageClient.generateWith(MODEL, prompt, references, "16:9")).thenReturn(image(bytes));
		when(imageStorage.store(BOOK_ID, baseName, bytes, "image/png")).thenReturn(baseName + ".png");
		when(imageStorage.read(BOOK_ID, baseName + ".png")).thenReturn(bytes);
	}

	/**
	 * Stubs a panel of a comic with no figures drawn from the input over the reference images.
	 */
	private void givenViewPanel(int index, PanelInput input, String aspectRatio, byte[]... references) {
		var sources = Arrays.stream(references).map(bytes -> new SourceImage(bytes, "image/png")).toList();
		when(imageClient.generateWith(MODEL, ComicPrompts.panel(STYLE, input), sources, aspectRatio))
				.thenReturn(image(PANEL_BYTES));
		when(imageStorage.store(BOOK_ID, "comic_100_p" + index + "_v1", PANEL_BYTES, "image/png"))
				.thenReturn("comic_100_p" + index + "_v1.png");
	}

	/**
	 * A one-panel comic of Darcy bowing, facing the left wall, with the look given for Darcy and one for a name the
	 * book does not know.
	 */
	private void givenDarcyLookComic(ComicScript.CastLook look) {
		givenReadyBook();
		givenSceneAndText();
		givenScript(new ComicScript(List.of(new ComicScript.Location("ballroom", "an empty ballroom",
						List.of(" window: left wall ", " "))), List.of(new ComicScript.Panel(PanelShot.MEDIUM,
						PanelAspect.PORTRAIT, 0, List.of(new ComicScript.Figure("Darcy", "bows", "")), "[A] bows", "",
						List.of(), null, CameraFacing.LEFT, null)),
				List.of(look, new ComicScript.CastLook("Nobody", "a hat", "", "", true, false))));
		givenStyleAndSetting();
		givenBackground("window: left wall", CameraFacing.LEFT);
	}

	private void givenDarcyPortrait() {
		when(portraitService.ensurePortrait(5L, SCENE_START)).thenReturn(CompletableFuture.completedFuture(
				PortraitDto.builder().id(50L).status(PortraitStatus.READY).build()));
		when(portraitRepository.findById(50L)).thenReturn(Optional.of(CharacterPortrait.builder().id(50L)
				.bookId(BOOK_ID).characterId(5L).status(PortraitStatus.READY).fileName("char_5_1_0.png")
				.mimeType("image/png").description("tall man in a great coat").build()));
	}

	private void givenLookImage() {
		when(imageStorage.store(BOOK_ID, "comic_100_look_5", LOOK_BYTES, "image/png"))
				.thenReturn("comic_100_look_5.png");
		when(imageStorage.read(BOOK_ID, "comic_100_look_5.png")).thenReturn(LOOK_BYTES);
	}

	/**
	 * Stubs the panel of {@link #givenDarcyLookComic} drawn with the figure and, after the background, the references.
	 */
	private void givenDarcyPanel(Figure figure, SourceImage... references) {
		var all = new ArrayList<SourceImage>();
		all.add(new SourceImage(BACKGROUND_BYTES, "image/png"));
		all.addAll(List.of(references));
		when(imageClient.generateWith(MODEL,
				ComicPrompts.panel(STYLE, new PanelInput(PanelShot.MEDIUM, "[A] bows", null,
				List.of(figure), 1, CameraFacing.LEFT, null, "window: left wall", CameraFacing.LEFT, SETTING, null)), all,
				"3:4"))
				.thenReturn(image(PANEL_BYTES));
		when(imageStorage.store(BOOK_ID, "comic_100_p0_v1", PANEL_BYTES, "image/png"))
				.thenReturn("comic_100_p0_v1.png");
	}

	/**
	 * A READY comic with one panel showing an unknown person, one dialog line and Darcy's look, to redraw.
	 */
	private Comic givenRedrawSource() {
		var source = givenFinishedComic(ComicStatus.READY);
		source.setUserPrompt("the insult");
		source.setScriptModel(SCRIPT_MODEL);
		locations.put(800L, ComicLocation.builder().id(800L).comicId(COMIC_ID).locationIndex(0)
				.description("an empty ballroom").roomLayout("window: left wall").build());
		var panel = givenPanel(source);
		panel.setCameraFacing(CameraFacing.LEFT);
		panel.setNarration("He bowed.");
		figures.put(300L, ComicPanelCharacter.builder().id(300L).panelId(panel.getId()).label("A").name("Stranger")
				.pose("bows").description("a tall soldier").build());
		lines.put(400L, ComicPanelLine.builder().id(400L).panelId(panel.getId()).lineIndex(0).text("Bah!")
				.delivery("grumbles").build());
		looks.put(600L, ComicCharacterLook.builder().id(600L).comicId(COMIC_ID).bookId(BOOK_ID).characterId(5L)
				.outfit("a nightshirt").differsFromReference(true).status(ImageStatus.READY)
				.fileName("comic_100_look_5.png").build());
		return source;
	}

	private Comic givenFinishedComic(ComicStatus status) {
		var comic = Comic.builder().id(COMIC_ID).bookId(BOOK_ID).sceneId(SCENE_ID).status(status).styleId(1L).build();
		comics.put(COMIC_ID, comic);
		backgrounds.put(700L, ComicBackground.builder().id(700L).comicId(COMIC_ID).bookId(BOOK_ID).locationIndex(0)
				.facing(CameraFacing.BACK).status(ImageStatus.READY).fileName("comic_100_bg.png").mimeType("image/png")
				.build());
		return comic;
	}

	private ComicPanel givenPanel(Comic comic) {
		var panel = ComicPanel.builder().id(200L).comicId(comic.getId()).panelIndex(0).shot(PanelShot.WIDE)
				.aspect(PanelAspect.WIDE).composition("a ballroom").backgroundId(700L).build();
		panels.put(panel.getId(), panel);
		return panel;
	}

	/**
	 * A finished comic whose first panel has a READY version 1 and a FAILED version 2, and a second WIDE panel showing
	 * "a door" with the camera facing and plate given, in a room with a door on its front wall.
	 */
	private ComicPanel givenSecondPanel(CameraFacing facing, Long backgroundId) {
		var comic = givenFinishedComic(ComicStatus.READY);
		var first = givenPanel(comic);
		var second = ComicPanel.builder().id(201L).comicId(COMIC_ID).panelIndex(1).shot(PanelShot.WIDE)
				.aspect(PanelAspect.WIDE).composition("a door").cameraFacing(facing).backgroundId(backgroundId).build();
		panels.put(second.getId(), second);
		images.put(498L, ComicPanelImage.builder().id(498L).panelId(first.getId()).comicId(COMIC_ID).bookId(BOOK_ID)
				.version(1).status(ImageStatus.READY).fileName("comic_100_p0_v1.png").mimeType("image/png").build());
		images.put(499L, ComicPanelImage.builder().id(499L).panelId(first.getId()).comicId(COMIC_ID).bookId(BOOK_ID)
				.version(2).status(ImageStatus.FAILED).build());
		locations.put(800L, ComicLocation.builder().id(800L).comicId(COMIC_ID).locationIndex(0)
				.description("an empty ballroom").roomLayout("door: front wall").build());
		return second;
	}

	/**
	 * A finished comic with one WIDE panel showing "a ballroom" and no image yet.
	 */
	private ComicPanel givenFinishedPanel() {
		var panel = givenPanel(givenFinishedComic(ComicStatus.READY));
		givenReadyBook();
		when(styleRepository.findById(1L)).thenReturn(Optional.of(style()));
		when(imageStorage.read(BOOK_ID, "comic_100_bg.png")).thenReturn(BACKGROUND_BYTES);
		return panel;
	}

	private static String ballroomPrompt() {
		return ComicPrompts.panel(STYLE, new PanelInput(PanelShot.WIDE, "a ballroom", null, List.of(), 1,
				CameraFacing.BACK, null, null, null, null, null));
	}

	private static byte[] png(java.awt.image.BufferedImage image) {
		return TestImages.png(image);
	}

	private static String backgroundPrompt() {
		return backgroundPrompt(null, CameraFacing.BACK);
	}

	private static String backgroundPrompt(String roomLayout, CameraFacing facing) {
		return ComicPrompts.background(STYLE, SETTING, "Assembly rooms", TimeOfDay.EVENING, "an empty ballroom",
				roomLayout, facing);
	}

	private static ComicScriptInput scriptInput() {
		return scriptInput(null, null);
	}

	/**
	 * @param darcyLooks     the book's looks of the cast member Darcy; null when the test does not load them
	 * @param elizabethLooks the same for Elizabeth
	 */
	private static ComicScriptInput scriptInput(String darcyLooks, String elizabethLooks) {
		return new ComicScriptInput("Before.", SCENE_TEXT, "After.", "Assembly rooms", "a crowded ballroom",
				TimeOfDay.EVENING, SETTING, List.of(new CastMember("Darcy", List.of("Mr. Darcy"), CharacterSex.MALE,
				true, darcyLooks), new CastMember("Elizabeth", List.of(), CharacterSex.FEMALE, false, elizabethLooks)),
				List.of(new RosterEntry("Jane", List.of())), null, null);
	}

	private static ComicScript script() {
		return script(" an empty ballroom ", List.of(
				new ComicScript.Panel(PanelShot.ESTABLISHING, PanelAspect.WIDE, null,
						List.of(new ComicScript.Figure("Mr. Darcy", "stands stiffly by Elizabeth", "")),
						"[A] watches Elizabeth dance", "",
						List.of(new ComicScript.Line("Darcy", "She is tolerable", " coldly ")), "He looked at her.",
						null, "He looked at her."),
				new ComicScript.Panel(PanelShot.CLOSE_UP, null, null,
						List.of(new ComicScript.Figure("Elizabeth", "laughs", "ignored for known characters"),
								new ComicScript.Figure("Stranger", "watches", " young man in a red coat ")),
						"[A] laughs while [B] watches", "two footmen",
						List.of(new ComicScript.Line("Mr. Darcy", "Not handsome enough to tempt me", "sneering, quietly"),
								new ComicScript.Line("Nobody", "Completely invented words here", " "),
								new ComicScript.Line("Darcy", " ", null)),
						"", null, " ")));
	}

	private static ComicScript script(String background, List<ComicScript.Panel> panels) {
		return new ComicScript(List.of(new ComicScript.Location("ballroom", background, List.of())), panels,
				List.of());
	}

	private static ComicScript.Panel panel(PanelShot shot, PanelAspect aspect, List<ComicScript.Figure> figures,
										   String composition, List<ComicScript.Line> dialog, String sourceQuote) {
		return new ComicScript.Panel(shot, aspect, null, figures, composition, "", dialog, sourceQuote, null, null);
	}

	private static ComicScript.Panel viewPanel(PanelShot shot, PanelAspect aspect, int location, CameraFacing facing,
											   String composition) {
		return new ComicScript.Panel(shot, aspect, location, List.of(), composition, "", List.of(), null, facing,
				null);
	}

	private static ComicBackgroundDto readyBackground(Long id, int locationIndex, CameraFacing facing,
													  Long sourceBackgroundId) {
		return ComicBackgroundDto.builder().id(id).locationIndex(locationIndex).facing(facing)
				.sourceBackgroundId(sourceBackgroundId).status(ImageStatus.READY).model(MODEL).costUsd(IMAGE_COST)
				.imageUrl("/api/comic-backgrounds/" + id).build();
	}

	private static ComicScene scene(Long bookId, Integer start, Integer end) {
		return new ComicScene(SCENE_ID, bookId, 3, start, end, "A ball.", null, null, TimeOfDay.UNKNOWN, List.of(),
				List.of(), null);
	}

	private static SceneOption option(Long sceneId, int sceneIndex, String summary) {
		return new SceneOption(sceneId, sceneIndex, null, TimeOfDay.UNKNOWN, List.of(), List.of(), summary);
	}

	private static ImageStyle style() {
		return ImageStyle.builder().id(1L).name("default").prompt(STYLE).build();
	}

	private static GeneratedImage image(byte[] bytes) {
		return new GeneratedImage(bytes, "image/png", 100, 1000);
	}

	private static ComicPanelImageDto readyImage(Long id, Long panelId) {
		return ComicPanelImageDto.builder().id(id).panelId(panelId).version(1).status(ImageStatus.READY).model(MODEL)
				.attempts(1)
				.costUsd(IMAGE_COST).imageUrl("/api/panel-images/" + id).build();
	}
}
