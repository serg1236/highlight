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
import com.highlight.exception.NoMatchingSceneException;
import com.highlight.exception.ResourceNotFoundException;
import com.highlight.repository.*;
import com.highlight.service.PortraitService;
import com.highlight.service.support.*;
import com.highlight.service.support.ComicPrompts.Figure;
import com.highlight.service.support.ComicPrompts.PanelInput;
import com.highlight.service.support.ComicScene.Member;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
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

	private static final String SCENE_TEXT = "He looked at her. \"She is tolerable,\" said Mr. Darcy. \"Not handsome "
											 + "enough to tempt me.\" Elizabeth laughed.";

	private static final String STYLE = "inked";

	private static final String SETTING = "Regency England";

	private static final String MODEL = "gemini-3.1-flash-image";

	private static final String SCRIPT_MODEL = "claude-sonnet-5-5";

	private static final byte[] BACKGROUND_BYTES = "background".getBytes(StandardCharsets.UTF_8);

	private static final byte[] PORTRAIT_BYTES = "portrait".getBytes(StandardCharsets.UTF_8);

	private static final byte[] PANEL_BYTES = "panel".getBytes(StandardCharsets.UTF_8);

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
	private ApplicationEventPublisher eventPublisher;

	private final Map<Long, Comic> comics = new LinkedHashMap<>();

	private final Map<Long, ComicPanel> panels = new LinkedHashMap<>();

	private final Map<Long, ComicPanelCharacter> figures = new LinkedHashMap<>();

	private final Map<Long, ComicPanelLine> lines = new LinkedHashMap<>();

	private final Map<Long, ComicPanelImage> images = new LinkedHashMap<>();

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
				.status(ComicStatus.PENDING).backgroundStatus(ImageStatus.PENDING).costUsd(BigDecimal.ZERO)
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
		givenScript(script());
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
		when(imageClient.generate(ComicPrompts.panel(STYLE, new PanelInput(PanelShot.ESTABLISHING,
						"[A] watches someone dance", null, List.of(new Figure("A", "stands stiffly by someone", 2,
						"tall man")), 1, SETTING, null)), List.of(background, new SourceImage(PORTRAIT_BYTES,
						"image/png")), "16:9")).thenReturn(image(PANEL_BYTES));
		when(imageClient.generate(ComicPrompts.panel(STYLE, new PanelInput(PanelShot.CLOSE_UP,
				"[A] laughs while [B] watches", "two footmen", List.of(
				new Figure("A", "laughs", null, "female; dark curls; white muslin gown worn by someone"),
				new Figure("B", "watches", null, "young man in a red coat")), 1, SETTING, null)),
				List.of(background), "1:1"))
				.thenReturn(image(PANEL_BYTES));
		when(imageClient.model()).thenReturn(MODEL);
		when(imageStorage.store(BOOK_ID, "comic_100_p0_v1", PANEL_BYTES, "image/png"))
				.thenReturn("comic_100_p0_v1.png");
		when(imageStorage.store(BOOK_ID, "comic_100_p1_v1", PANEL_BYTES, "image/png"))
				.thenReturn("comic_100_p1_v1.png");

		// when
		service.create(BOOK_ID, ComicRequest.builder().sceneId(SCENE_ID).build());

		// then
		var tolerable = SCENE_START + SCENE_TEXT.indexOf("She is tolerable");
		var tempt = SCENE_TEXT.indexOf("Not handsome");
		var expected = ComicDto.builder().id(COMIC_ID).bookId(BOOK_ID).sceneId(SCENE_ID).status(ComicStatus.READY)
				.scriptModel(SCRIPT_MODEL).backgroundDescription("an empty ballroom")
				.backgroundStatus(ImageStatus.READY).backgroundUrl("/api/comics/100/background")
				.costUsd(BigDecimal.ZERO).imageCostUsd(BigDecimal.ZERO)
				.panels(List.of(
						ComicPanelDto.builder().id(200L).panelIndex(0).shot(PanelShot.ESTABLISHING)
								.aspect(PanelAspect.WIDE).composition("[A] watches someone dance")
								.sourceQuote("He looked at her").sourceStart(SCENE_START).sourceEnd(SCENE_START + 16)
								.characters(List.of(ComicPanelCharacterDto.builder().label("A").name("Mr. Darcy")
										.characterId(5L).portraitId(50L).pose("stands stiffly by someone").build()))
								.lines(List.of(ComicPanelLineDto.builder().lineIndex(0).speakerCharacterId(5L)
										.speakerName("Darcy").text("She is tolerable").startOffset(tolerable)
										.endOffset(tolerable + 16).build()))
								.images(List.of(readyImage(500L, 200L)))
								.build(),
						ComicPanelDto.builder().id(201L).panelIndex(1).shot(PanelShot.CLOSE_UP)
								.aspect(PanelAspect.SQUARE).composition("[A] laughs while [B] watches")
								.extras("two footmen")
								.characters(List.of(
										ComicPanelCharacterDto.builder().label("A").name("Elizabeth").characterId(6L)
												.pose("laughs").build(),
										ComicPanelCharacterDto.builder().label("B").name("Stranger").pose("watches")
												.build()))
								.lines(List.of(
										ComicPanelLineDto.builder().lineIndex(0).speakerCharacterId(5L)
												.speakerName("Mr. Darcy").text("Not handsome enough to tempt him")
												.startOffset(SCENE_START + tempt)
												.endOffset(SCENE_START + SCENE_TEXT.indexOf("tempt") + 5).build(),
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
	void runComic_portraitRequestFails_drawsCharacterWithoutReference() {
		// given
		var service = service(Runnable::run);
		givenReadyBook();
		givenSceneAndText();
		givenScript(new ComicScript("an empty ballroom", List.of(panel(PanelShot.MEDIUM, PanelAspect.PORTRAIT,
				List.of(new ComicScript.Figure("Darcy", "bows", "")), "[A] bows", List.of(), null))));
		when(subjectLoader.load(5L)).thenReturn(new PortraitSubject(5L, BOOK_ID, CharacterSex.MALE, List.of(), 0, 1,
				1, SceneBoundaries.NONE));
		givenStyleAndSetting();
		when(portraitService.ensurePortrait(5L, SCENE_START)).thenThrow(new ConflictException("not ready"));
		givenBackground();
		when(imageClient.generate(ComicPrompts.panel(STYLE, new PanelInput(PanelShot.MEDIUM, "[A] bows", null,
						List.of(new Figure("A", "bows", null, "male")), 1, SETTING, null)),
				List.of(new SourceImage(BACKGROUND_BYTES, "image/png")), "3:4")).thenReturn(image(PANEL_BYTES));
		when(imageClient.model()).thenReturn(MODEL);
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
		givenScript(new ComicScript("an empty ballroom", List.of(
				panel(PanelShot.WIDE, PanelAspect.WIDE, List.of(new ComicScript.Figure("Stranger", "enters", "a tall "
						+ "soldier"), new ComicScript.Figure("Jane", "sits", "")), "[A] enters", List.of(), null),
				panel(PanelShot.WIDE, PanelAspect.WIDE, List.of(new ComicScript.Figure("stranger", "bows",
						"a short sailor")), "[A] bows", List.of(), null))));
		givenStyleAndSetting();
		when(portraitService.ensurePortrait(7L, SCENE_START)).thenReturn(CompletableFuture.failedFuture(
				new IllegalStateException("gemini down")));
		when(subjectLoader.load(7L)).thenThrow(new IllegalStateException("db down"));
		givenBackground();
		when(imageClient.generate(contains("Panel: person A"), anyList(), eq("16:9"))).thenReturn(image(PANEL_BYTES));
		when(imageClient.model()).thenReturn(MODEL);
		when(imageStorage.store(eq(BOOK_ID), startsWith("comic_100_p"), eq(PANEL_BYTES), eq("image/png")))
				.thenReturn("comic_100_p0_v1.png");

		// when
		service.create(BOOK_ID, ComicRequest.builder().sceneId(SCENE_ID).build());

		// then
		assertEquals(List.of("a tall soldier", "a tall soldier"), List.of(figures.get(300L).getDescription(),
				figures.get(302L).getDescription()));
		assertNull(figures.get(301L).getDescription());
		verify(imageClient, times(2)).generate(contains("Person A: a tall soldier"), anyList(), eq("16:9"));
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
		assertEquals(List.of(ComicStatus.FAILED, ImageStatus.FAILED, "ExtractionException: Model stopped with refusal"),
				List.of(comic.getStatus(), comic.getBackgroundStatus(), comic.getErrorMessage()));
		verify(imageClient, never()).generate(anyString(), anyList(), anyString());
	}

	@Test
	void runComic_backgroundBlocked_marksComicFailedWithCause() {
		// given
		var service = service(Runnable::run);
		givenReadyBook();
		givenSceneAndText();
		givenScript(new ComicScript("an empty ballroom", List.of(panel(PanelShot.WIDE, PanelAspect.WIDE, List.of(),
				"a ballroom", List.of(), null))));
		givenStyleAndSetting(false);
		when(imageClient.generate(backgroundPrompt(), List.of(), "16:9"))
				.thenThrow(new ImageGenerationException("Prompt blocked: SAFETY"));

		// when
		service.create(BOOK_ID, ComicRequest.builder().sceneId(SCENE_ID).build());

		// then
		var comic = comics.get(COMIC_ID);
		assertEquals(List.of(ComicStatus.FAILED, ImageStatus.FAILED, "ImageGenerationException: Prompt blocked: SAFETY"),
				List.of(comic.getStatus(), comic.getBackgroundStatus(), comic.getErrorMessage()));
		assertTrue(images.isEmpty());
	}

	@Test
	void runComic_everyPanelFails_marksComicFailedWithFirstError() {
		// given
		var service = service(Runnable::run);
		givenReadyBook();
		givenSceneAndText();
		givenScript(new ComicScript("an empty ballroom", List.of(
				panel(PanelShot.WIDE, PanelAspect.WIDE, List.of(), "a ballroom", List.of(), null),
				panel(PanelShot.WIDE, PanelAspect.WIDE, List.of(), "a door", List.of(), null))));
		givenStyleAndSetting();
		givenBackground();
		when(imageClient.generate(contains("Panel: a"), anyList(), eq("16:9")))
				.thenThrow(new ImageGenerationException("Model stopped with IMAGE_SAFETY"));

		// when
		service.create(BOOK_ID, ComicRequest.builder().sceneId(SCENE_ID).build());

		// then
		var comic = comics.get(COMIC_ID);
		assertEquals(List.of(ComicStatus.FAILED, ImageStatus.READY,
						"All panels failed; first: ImageGenerationException: Model stopped with IMAGE_SAFETY"),
				List.of(comic.getStatus(), comic.getBackgroundStatus(), comic.getErrorMessage()));
		assertEquals(List.of(ImageStatus.FAILED, ImageStatus.FAILED),
				images.values().stream().map(ComicPanelImage::getStatus).toList());
	}

	@Test
	void runComic_panelSaveFails_deletesStoredFile() {
		// given
		var service = service(Runnable::run);
		givenReadyBook();
		givenSceneAndText();
		givenScript(new ComicScript("an empty ballroom", List.of(panel(PanelShot.WIDE, PanelAspect.WIDE, List.of(),
				"a ballroom", List.of(), null))));
		givenStyleAndSetting();
		givenBackground();
		when(imageClient.generate(contains("Panel: a ballroom"), anyList(), eq("16:9"))).thenReturn(image(PANEL_BYTES));
		when(imageClient.model()).thenReturn(MODEL);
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
		when(imageClient.generate(ComicPrompts.panel(STYLE, new PanelInput(PanelShot.WIDE, "a ballroom", null,
						List.of(), 1, null, "make it rain")), List.of(new SourceImage(BACKGROUND_BYTES, "image/png")),
				"16:9")).thenReturn(image(PANEL_BYTES));
		when(imageClient.model()).thenReturn(MODEL);
		when(imageStorage.store(BOOK_ID, "comic_100_p0_v2", PANEL_BYTES, "image/png"))
				.thenReturn("comic_100_p0_v2.png");

		// when
		var actual = service.regeneratePanel(panel.getId(), " make it rain ");
		runQueuedJobs();

		// then
		assertEquals(ComicPanelImageDto.builder().id(500L).panelId(panel.getId()).version(2)
				.status(ImageStatus.PENDING).userPrompt("make it rain").costUsd(BigDecimal.ZERO).build(), actual);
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
		when(imageClient.generate(contains("Panel: a ballroom"), anyList(), eq("16:9"))).thenReturn(image(PANEL_BYTES));
		when(imageClient.model()).thenReturn(MODEL);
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
		givenFinishedComic(ComicStatus.FAILED).setBackgroundStatus(ImageStatus.FAILED);

		// when / then
		assertThrows(ResourceNotFoundException.class, () -> service.getBackground(COMIC_ID));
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

	private ComicServiceImpl service(Executor executor) {
		var pricing = new AnthropicProperties.Pricing(new BigDecimal("1.00"), new BigDecimal("5.00"), 100_000,
				new BigDecimal("1.00"), new BigDecimal("5.00"));
		var anthropic = new AnthropicProperties("key", "https://api.anthropic.com", "claude-haiku-5-5", 32000,
				new AnthropicProperties.Effort("medium", "low"), Duration.ofMinutes(1), 0, pricing);
		var comic = new ComicProperties(SCRIPT_MODEL, "medium", "medium", new AnthropicProperties.Pricing(
				new BigDecimal("2.00"), new BigDecimal("10.00"), 1_000_000, new BigDecimal("2.00"),
				new BigDecimal("10.00")), 1500, 1);
		var image = new ImageProperties("key", "https://example.test", MODEL, "3:4", Duration.ofMinutes(1), 1,
				new ImageProperties.Pricing(new BigDecimal("0.30"), new BigDecimal("30.00")));
		return new ComicServiceImpl(comicRepository, panelRepository, panelCharacterRepository, lineRepository,
				panelImageRepository, bookRepository, contentRepository, portraitRepository, styleRepository,
				settingRepository, sceneLoader, subjectLoader, selectionClient, scriptClient, imageClient, portraitService,
				imageStorage, new QuoteLocator(), new CostCalculator(anthropic), comic, image, eventPublisher,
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
		when(scriptClient.write(scriptInput())).thenReturn(new ExtractionResponse<>(script, SCRIPT_USAGE));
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
		when(imageClient.generate(backgroundPrompt(), List.of(), "16:9")).thenReturn(image(BACKGROUND_BYTES));
		when(imageStorage.store(BOOK_ID, "comic_100_bg", BACKGROUND_BYTES, "image/png"))
				.thenReturn("comic_100_bg.png");
		when(imageStorage.read(BOOK_ID, "comic_100_bg.png")).thenReturn(BACKGROUND_BYTES);
	}

	private Comic givenFinishedComic(ComicStatus status) {
		var comic = Comic.builder().id(COMIC_ID).bookId(BOOK_ID).sceneId(SCENE_ID).status(status).styleId(1L)
				.backgroundStatus(ImageStatus.READY).backgroundFileName("comic_100_bg.png")
				.backgroundMimeType("image/png").build();
		comics.put(COMIC_ID, comic);
		return comic;
	}

	private ComicPanel givenPanel(Comic comic) {
		var panel = ComicPanel.builder().id(200L).comicId(comic.getId()).panelIndex(0).shot(PanelShot.WIDE)
				.aspect(PanelAspect.WIDE).composition("a ballroom").build();
		panels.put(panel.getId(), panel);
		return panel;
	}

	private static String backgroundPrompt() {
		return ComicPrompts.background(STYLE, SETTING, "Assembly rooms", TimeOfDay.EVENING, "an empty ballroom");
	}

	private static ComicScriptInput scriptInput() {
		return new ComicScriptInput("Before.", SCENE_TEXT, "After.", "Assembly rooms", "a crowded ballroom",
				TimeOfDay.EVENING, SETTING, List.of(new CastMember("Darcy", List.of("Mr. Darcy"), CharacterSex.MALE,
				true), new CastMember("Elizabeth", List.of(), CharacterSex.FEMALE, false)),
				List.of(new RosterEntry("Jane", List.of())), null, null);
	}

	private static ComicScript script() {
		return new ComicScript(" an empty ballroom ", List.of(
				panel(PanelShot.ESTABLISHING, PanelAspect.WIDE,
						List.of(new ComicScript.Figure("Mr. Darcy", "stands stiffly by Elizabeth", "")),
						"[A] watches Elizabeth dance", List.of(new ComicScript.Line("Darcy", "She is tolerable")),
						"He looked at her."),
				new ComicScript.Panel(PanelShot.CLOSE_UP, null,
						List.of(new ComicScript.Figure("Elizabeth", "laughs", "ignored for known characters"),
								new ComicScript.Figure("Stranger", "watches", " young man in a red coat ")),
						"[A] laughs while [B] watches", "two footmen",
						List.of(new ComicScript.Line("Mr. Darcy", "Not handsome enough to tempt him"),
								new ComicScript.Line("Nobody", "Completely invented words here"),
								new ComicScript.Line("Darcy", " ")),
						"")));
	}

	private static ComicScript.Panel panel(PanelShot shot, PanelAspect aspect, List<ComicScript.Figure> figures,
										   String composition, List<ComicScript.Line> dialog, String sourceQuote) {
		return new ComicScript.Panel(shot, aspect, figures, composition, "", dialog, sourceQuote);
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
				.costUsd(IMAGE_COST).imageUrl("/api/panel-images/" + id).build();
	}
}
