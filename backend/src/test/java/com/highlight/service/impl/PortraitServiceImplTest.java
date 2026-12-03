package com.highlight.service.impl;

import com.highlight.ai.*;
import com.highlight.ai.ImageGenerationClient.SourceImage;
import com.highlight.ai.PortraitDescriptionInput.SettingSummary;
import com.highlight.ai.PortraitDescriptionInput.Trait;
import com.highlight.config.AnthropicProperties;
import com.highlight.config.ImageProperties;
import com.highlight.config.PortraitProperties;
import com.highlight.dto.PortraitDto;
import com.highlight.dto.PortraitImage;
import com.highlight.dto.PortraitRequestResult;
import com.highlight.entity.*;
import com.highlight.exception.ConflictException;
import com.highlight.exception.ResourceNotFoundException;
import com.highlight.repository.*;
import com.highlight.service.support.ArchivedBookGuard;
import com.highlight.service.support.CostCalculator;
import com.highlight.service.support.ImageStorage;
import com.highlight.service.support.PortraitPrompts;
import com.highlight.service.support.PortraitSubject;
import com.highlight.service.support.PortraitSubjectLoader;
import com.highlight.service.support.SceneBoundaries;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.Executor;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PortraitServiceImplTest {

	private static final Long BOOK_ID = 1L;

	private static final String STYLE = "inked style";

	private static final byte[] BYTES = "png".getBytes(StandardCharsets.UTF_8);

	private static final byte[] SOURCE_BYTES = "source".getBytes(StandardCharsets.UTF_8);

	private static final String MODEL = "gemini-3.1-flash-image";

	private static final TokenUsage DESCRIPTION_USAGE = new TokenUsage(300, 60);

	/**
	 * 300 x 1.00 + 60 x 5.00 per million tokens.
	 */
	private static final BigDecimal DESCRIPTION_COST = new BigDecimal("0.000600");

	/**
	 * 100 x 0.30 + 1000 x 30.00 per million tokens.
	 */
	private static final BigDecimal IMAGE_COST = new BigDecimal("0.030030");

	private static final SettingSummary SETTING = new SettingSummary(Realism.REALISTIC, "c. 1811", "England",
			"empire-waist gowns", "Regency England");

	@Mock
	private CharacterPortraitRepository portraitRepository;

	@Mock
	private ImageStyleRepository styleRepository;

	@Mock
	private BookRepository bookRepository;

	@Mock
	private BookCharacterRepository characterRepository;

	@Mock
	private BookSettingRepository settingRepository;

	@Mock
	private PortraitSubjectLoader subjectLoader;

	@Mock
	private PortraitDescriptionClient descriptionClient;

	@Mock
	private ImageGenerationClient imageClient;

	@Mock
	private ImageStorage imageStorage;

	@Mock
	private ArchivedBookGuard archivedBookGuard;

	/**
	 * In-memory rows behind the portrait repository mock.
	 */
	private final Map<Long, CharacterPortrait> rows = new LinkedHashMap<>();

	private final List<Runnable> queuedJobs = new ArrayList<>();

	private long nextId = 100;

	private boolean failReadySave;

	private Book book;

	@BeforeEach
	void setUp() {
		book = Book.builder().id(BOOK_ID).status(BookStatus.READY).build();
		givenPortraitRows();
	}

	@Test
	void generateInitial_ranksEligibleCharactersAndGeneratesTheirBases() {
		// given
		var service = service(Runnable::run, 3);
		book.setStatus(BookStatus.GENERATING_CHARACTERS);
		when(bookRepository.findById(BOOK_ID)).thenReturn(Optional.of(book));
		var speaker = subject(6L, 200, 3, 3, observation(61L, ObservationKind.APPEARANCE, ObservationCategory.HAIR,
				"black hair", 100));
		var regular = subject(5L, 150, 5, 1,
				observation(51L, ObservationKind.APPEARANCE, ObservationCategory.HAIR, "auburn hair", 50),
				observation(52L, ObservationKind.CLOTHING, ObservationCategory.OUTERWEAR, "grey coat", 500));
		var tooFewScenes = subject(7L, 0, 1, 1, observation(71L, ObservationKind.APPEARANCE,
				ObservationCategory.HAIR, "fair hair", 10));
		var undescribed = subject(8L, 0, 4, 4, observation(81L, ObservationKind.APPEARANCE,
				ObservationCategory.HAIR, "unlocated", null));
		var lessSignificant = subject(9L, 0, 2, 0, observation(91L, ObservationKind.APPEARANCE,
				ObservationCategory.HAIR, "grey hair", 10));
		var noAppearance = subject(10L, 300, 2, 1,
				observation(101L, ObservationKind.ROLE, ObservationCategory.SOCIAL_CLASS, "gentry", 20),
				observation(102L, ObservationKind.CLOTHING, ObservationCategory.OUTFIT, "riding habit", 40));
		when(subjectLoader.loadBook(BOOK_ID)).thenReturn(List.of(regular, tooFewScenes, undescribed, lessSignificant,
				noAppearance, speaker));
		givenStyleAndSetting();
		when(imageClient.model()).thenReturn(MODEL);
		givenGeneration(speaker, input(List.of(new Trait(ObservationCategory.HAIR, "black hair", false, false)), List.of()),
				"tall man, black hair", "char_6_1_0.png");
		givenGeneration(regular, input(List.of(new Trait(ObservationCategory.HAIR, "auburn hair", false, false)),
				List.of(new Trait(ObservationCategory.OUTERWEAR, "grey coat", false, true))), "young woman, auburn hair",
				"char_5_1_0.png");
		givenGeneration(noAppearance, new PortraitDescriptionInput(CharacterSex.FEMALE, List.of(),
						List.of(new Trait(ObservationCategory.OUTFIT, "riding habit", false, false)),
						List.of(new Trait(ObservationCategory.SOCIAL_CLASS, "gentry", false, false)), SETTING),
				"poised lady in a riding habit", "char_10_1_0.png");
		var expected = List.of(
				readyBase(6L, "tall man, black hair", "char_6_1_0.png", false),
				readyBase(5L, "young woman, auburn hair", "char_5_1_0.png", false),
				readyBase(10L, "poised lady in a riding habit", "char_10_1_0.png", true));

		// when
		service.generateInitial(BOOK_ID);

		// then
		assertEquals(expected, snapshots());
		verify(bookRepository).updateStatus(eq(BOOK_ID), eq(BookStatus.READY), isNull(), any(Instant.class));
		verify(bookRepository, times(3)).addPortraitUsage(BOOK_ID, 300, 60, DESCRIPTION_COST, IMAGE_COST);
	}

	@Test
	void generateInitial_everyPortraitFails_bookReadyWithFirstError() {
		// given
		var service = service(Runnable::run, 8);
		book.setStatus(BookStatus.GENERATING_CHARACTERS);
		when(bookRepository.findById(BOOK_ID)).thenReturn(Optional.of(book));
		var anna = subject(5L, 150, 3, 1, observation(51L, ObservationKind.APPEARANCE, ObservationCategory.HAIR,
				"auburn hair", 50));
		when(subjectLoader.loadBook(BOOK_ID)).thenReturn(List.of(anna));
		when(subjectLoader.load(5L)).thenReturn(anna);
		givenStyleAndSetting();
		when(descriptionClient.describe(input(List.of(new Trait(ObservationCategory.HAIR, "auburn hair", false, false)),
				List.of()))).thenReturn(new ExtractionResponse<>(new PortraitDescription("woman", List.of()),
				DESCRIPTION_USAGE));
		when(imageClient.generate(PortraitPrompts.base(STYLE, "woman")))
				.thenThrow(new ImageGenerationException("Prompt blocked: SAFETY"));

		// when
		service.generateInitial(BOOK_ID);

		// then
		var portrait = rows.get(100L);
		assertEquals(PortraitStatus.FAILED, portrait.getStatus());
		assertEquals("ImageGenerationException: Prompt blocked: SAFETY", portrait.getErrorMessage());
		verify(bookRepository).updateStatus(eq(BOOK_ID), eq(BookStatus.READY),
				eq("All portraits failed; first: ImageGenerationException: Prompt blocked: SAFETY"), any(Instant.class));
		verify(imageStorage, never()).store(anyLong(), anyLong(), anyInt(), anyInt(), any(), anyString());
		verify(bookRepository, never()).addPortraitUsage(anyLong(), anyLong(), anyLong(), any(), any());
	}

	@Test
	void generateInitial_noEligibleCharacter_bookReadyAtOnce() {
		// given
		var service = service(Runnable::run, 8);
		book.setStatus(BookStatus.GENERATING_CHARACTERS);
		when(bookRepository.findById(BOOK_ID)).thenReturn(Optional.of(book));
		when(subjectLoader.loadBook(BOOK_ID)).thenReturn(List.of(subject(5L, 0, 1, 1)));

		// when
		service.generateInitial(BOOK_ID);

		// then
		assertTrue(rows.isEmpty());
		verify(bookRepository).updateStatus(eq(BOOK_ID), eq(BookStatus.READY), isNull(), any(Instant.class));
	}

	@ParameterizedTest
	@EnumSource(value = BookStatus.class, names = {"FAILED", "READY", "EXTRACTING_SCENES"})
	void generateInitial_bookNotGeneratingCharacters_doesNothing(BookStatus status) {
		// given
		var service = service(Runnable::run, 8);
		book.setStatus(status);
		when(bookRepository.findById(BOOK_ID)).thenReturn(Optional.of(book));

		// when
		service.generateInitial(BOOK_ID);

		// then
		verify(subjectLoader, never()).loadBook(anyLong());
		verify(bookRepository, never()).updateStatus(anyLong(), any(), any(), any());
	}

	@Test
	void generateInitial_loadingFails_bookReadyWithError() {
		// given
		var service = service(Runnable::run, 8);
		book.setStatus(BookStatus.GENERATING_CHARACTERS);
		when(bookRepository.findById(BOOK_ID)).thenReturn(Optional.of(book));
		when(subjectLoader.loadBook(BOOK_ID)).thenThrow(new IllegalStateException("db down"));

		// when
		assertDoesNotThrow(() -> service.generateInitial(BOOK_ID));

		// then
		verify(bookRepository).updateStatus(eq(BOOK_ID), eq(BookStatus.READY),
				eq("Portrait generation failed: IllegalStateException: db down"), any(Instant.class));
	}

	@Test
	void requestPortrait_readyBase_returnsHighestReadyVersion() {
		// given
		var service = service(queuedJobs::add, 8);
		givenSubject(subject(5L, 150, 3, 1));
		givenReadyBook();
		row(5L, PortraitKind.BASE, PortraitStatus.READY, 0, 1);
		var edited = row(5L, PortraitKind.EDIT, PortraitStatus.READY, 0, 2);
		row(5L, PortraitKind.EDIT, PortraitStatus.FAILED, 0, 3);

		// when
		var actual = service.requestPortrait(5L, null);

		// then
		assertEquals(new PortraitRequestResult(dto(edited), false), actual);
		assertTrue(queuedJobs.isEmpty());
	}

	@Test
	void requestPortrait_offsetWithStateUnchangedSinceBase_returnsBase() {
		// given
		var service = service(queuedJobs::add, 8);
		givenSubject(subject(5L, 150, 3, 1,
				observation(51L, ObservationKind.APPEARANCE, ObservationCategory.HAIR, "auburn hair", 50),
				observation(52L, ObservationKind.CLOTHING, ObservationCategory.OUTERWEAR, "grey coat", 500)));
		givenReadyBook();
		var base = row(5L, PortraitKind.BASE, PortraitStatus.READY, 0, 1);

		// when
		var actual = service.requestPortrait(5L, 499);

		// then
		assertEquals(new PortraitRequestResult(dto(base), false), actual);
	}

	@Test
	void requestPortrait_noBase_queuesAndGeneratesBase() {
		// given
		var service = service(queuedJobs::add, 8);
		var anna = subject(5L, 150, 3, 1, observation(51L, ObservationKind.APPEARANCE, ObservationCategory.HAIR,
				"auburn hair", 50));
		givenReadyBook();
		givenStyleAndSetting();
		when(imageClient.model()).thenReturn(MODEL);
		givenGeneration(anna, input(List.of(new Trait(ObservationCategory.HAIR, "auburn hair", false, false)), List.of()),
				"woman", "char_5_1_0.png");

		// when
		var actual = service.requestPortrait(5L, null);

		// then
		assertTrue(actual.queued());
		assertEquals(PortraitStatus.PENDING, actual.portrait().getStatus());
		runQueuedJobs();
		assertEquals(List.of(readyBase(5L, "woman", "char_5_1_0.png", false)), snapshots());
	}

	@Test
	void requestPortrait_baseStillGenerating_returnsItWithoutNewVersion() {
		// given
		var service = service(queuedJobs::add, 8);
		givenSubject(subject(5L, 150, 3, 1));
		givenReadyBook();
		var running = row(5L, PortraitKind.BASE, PortraitStatus.GENERATING, 0, 1);

		// when
		var actual = service.requestPortrait(5L, null);

		// then
		assertEquals(new PortraitRequestResult(dto(running), true), actual);
		assertEquals(1, rows.size());
		assertTrue(queuedJobs.isEmpty());
	}

	@Test
	void requestPortrait_laterState_queuesLookEditedFromLatestBase() {
		// given
		var service = service(queuedJobs::add, 8);
		var anna = subject(5L, 150, 3, 1,
				observation(51L, ObservationKind.APPEARANCE, ObservationCategory.HAIR, "auburn hair", 50),
				observation(52L, ObservationKind.CLOTHING, ObservationCategory.OUTERWEAR, "grey coat", 500));
		givenSubject(anna);
		givenReadyBook();
		row(5L, PortraitKind.BASE, PortraitStatus.READY, 0, 1);
		var base = row(5L, PortraitKind.EDIT, PortraitStatus.READY, 0, 2);
		givenStyleAndSetting();
		when(imageStorage.read(BOOK_ID, base.getFileName())).thenReturn(SOURCE_BYTES);
		when(descriptionClient.describe(input(List.of(new Trait(ObservationCategory.HAIR, "auburn hair", false, false)),
				List.of(new Trait(ObservationCategory.OUTERWEAR, "grey coat", false, false)))))
				.thenReturn(new ExtractionResponse<>(new PortraitDescription("woman in grey coat", List.of()),
						DESCRIPTION_USAGE));
		when(imageClient.edit(PortraitPrompts.look(STYLE, "woman in grey coat"),
				new SourceImage(SOURCE_BYTES, "image/png"))).thenReturn(image());
		when(imageClient.model()).thenReturn(MODEL);
		when(imageStorage.store(BOOK_ID, 5L, 1, 500, BYTES, "image/png")).thenReturn("char_5_1_500.png");

		// when
		var actual = service.requestPortrait(5L, 800);
		runQueuedJobs();

		// then
		assertTrue(actual.queued());
		var look = rows.get(actual.portrait().getId());
		assertEquals(new Snapshot(5L, PortraitKind.LOOK, PortraitStatus.READY, 500, 1, base.getId(), 1L,
				"woman in grey coat", null, false, "char_5_1_500.png", "image/png", MODEL, 100, 1000,
				DESCRIPTION_COST.add(IMAGE_COST), null), snapshot(look));
	}

	@Test
	void requestPortrait_afterTemporaryStateExpired_queuesLookWithoutIt() {
		// given
		var service = service(queuedJobs::add, 8);
		var bruise = observation(52L, ObservationKind.APPEARANCE, ObservationCategory.FACE, "bruised eye", 300);
		bruise.setTemporary(true);
		var anna = new PortraitSubject(5L, BOOK_ID, CharacterSex.FEMALE, List.of(observation(51L,
				ObservationKind.APPEARANCE, ObservationCategory.HAIR, "auburn hair", 50), bruise), 150, 3, 1,
				new SceneBoundaries(List.of(200, 400, 600)));
		givenSubject(anna);
		givenReadyBook();
		var base = row(5L, PortraitKind.BASE, PortraitStatus.READY, 0, 1);
		givenStyleAndSetting();
		when(imageStorage.read(BOOK_ID, base.getFileName())).thenReturn(SOURCE_BYTES);
		when(descriptionClient.describe(input(List.of(new Trait(ObservationCategory.HAIR, "auburn hair", false,
				false)), List.of()))).thenReturn(new ExtractionResponse<>(new PortraitDescription("woman",
				List.of()), DESCRIPTION_USAGE));
		when(imageClient.edit(PortraitPrompts.look(STYLE, "woman"), new SourceImage(SOURCE_BYTES, "image/png")))
				.thenReturn(image());
		when(imageClient.model()).thenReturn(MODEL);
		when(imageStorage.store(BOOK_ID, 5L, 1, 400, BYTES, "image/png")).thenReturn("char_5_1_400.png");

		// when
		var actual = service.requestPortrait(5L, 500);
		runQueuedJobs();

		// then
		var look = rows.get(actual.portrait().getId());
		assertEquals(new Snapshot(5L, PortraitKind.LOOK, PortraitStatus.READY, 400, 1, base.getId(), 1L, "woman",
				null, false, "char_5_1_400.png", "image/png", MODEL, 100, 1000, DESCRIPTION_COST.add(IMAGE_COST),
				null), snapshot(look));
	}

	@Test
	void requestPortrait_lookWithoutBase_generatesBaseThenLook() {
		// given
		var service = service(queuedJobs::add, 8);
		var anna = subject(5L, 150, 3, 1,
				observation(51L, ObservationKind.APPEARANCE, ObservationCategory.HAIR, "auburn hair", 50),
				observation(52L, ObservationKind.CLOTHING, ObservationCategory.OUTERWEAR, "grey coat", 500));
		givenSubject(anna);
		givenReadyBook();
		givenStyleAndSetting();
		var traits = List.of(new Trait(ObservationCategory.HAIR, "auburn hair", false, false));
		when(descriptionClient.describe(input(traits,
				List.of(new Trait(ObservationCategory.OUTERWEAR, "grey coat", false, true))))).thenReturn(
				new ExtractionResponse<>(new PortraitDescription("woman", List.of()), DESCRIPTION_USAGE));
		when(descriptionClient.describe(input(traits,
				List.of(new Trait(ObservationCategory.OUTERWEAR, "grey coat", false, false))))).thenReturn(
				new ExtractionResponse<>(new PortraitDescription("woman in grey coat", List.of()), DESCRIPTION_USAGE));
		when(imageClient.generate(PortraitPrompts.base(STYLE, "woman"))).thenReturn(image());
		when(imageClient.model()).thenReturn(MODEL);
		when(imageStorage.store(BOOK_ID, 5L, 1, 0, BYTES, "image/png")).thenReturn("char_5_1_0.png");
		when(imageStorage.read(BOOK_ID, "char_5_1_0.png")).thenReturn(BYTES);
		when(imageClient.edit(PortraitPrompts.look(STYLE, "woman in grey coat"), new SourceImage(BYTES, "image/png")))
				.thenReturn(image());
		when(imageStorage.store(BOOK_ID, 5L, 1, 500, BYTES, "image/png")).thenReturn("char_5_1_500.png");

		// when
		var actual = service.requestPortrait(5L, 800);
		runQueuedJobs();

		// then
		assertEquals(101L, actual.portrait().getId());
		assertEquals(List.of(PortraitStatus.READY, PortraitStatus.READY),
				List.of(rows.get(100L).getStatus(), rows.get(101L).getStatus()));
		assertEquals(100L, rows.get(101L).getParentId());
	}

	@Test
	void requestPortrait_lookWhileBaseGenerating_shouldThrowException() {
		// given
		var service = service(queuedJobs::add, 8);
		givenSubject(subject(5L, 150, 3, 1,
				observation(52L, ObservationKind.CLOTHING, ObservationCategory.OUTERWEAR, "grey coat", 500)));
		givenReadyBook();
		row(5L, PortraitKind.BASE, PortraitStatus.PENDING, 0, 1);

		// when / then
		assertThrows(ConflictException.class, () -> service.requestPortrait(5L, 800));
		assertEquals(1, rows.size());
	}

	@ParameterizedTest
	@EnumSource(value = BookStatus.class, names = {"UPLOADED", "EXTRACTING_CHARACTERS", "EXTRACTING_SCENES",
			"FAILED"})
	void requestPortrait_bookNotExtracted_shouldThrowException(BookStatus status) {
		// given
		var service = service(queuedJobs::add, 8);
		givenSubject(subject(5L, 150, 3, 1));
		book.setStatus(status);
		when(bookRepository.findById(BOOK_ID)).thenReturn(Optional.of(book));

		// when / then
		assertThrows(ConflictException.class, () -> service.requestPortrait(5L, null));
		assertTrue(rows.isEmpty());
	}

	@Test
	void requestPortrait_archivedBook_shouldThrowException() {
		// given
		var service = service(queuedJobs::add, 8);
		givenSubject(subject(5L, 150, 3, 1));
		givenArchivedBook();

		// when / then
		assertThrows(ConflictException.class, () -> service.requestPortrait(5L, null));
		assertTrue(rows.isEmpty());
	}

	/**
	 * Comics started before the book was archived still get their portraits.
	 */
	@Test
	void ensurePortrait_doesNotCheckArchive() {
		// given
		var service = service(queuedJobs::add, 8);
		givenSubject(subject(5L, 150, 3, 1));
		givenReadyBook();

		// when
		service.ensurePortrait(5L, 100);

		// then
		verifyNoInteractions(archivedBookGuard);
	}

	@Test
	void ensurePortrait_readySlot_completesAtOnce() {
		// given
		var service = service(queuedJobs::add, 8);
		givenSubject(subject(5L, 150, 3, 1));
		givenReadyBook();
		var base = row(5L, PortraitKind.BASE, PortraitStatus.READY, 0, 1);

		// when
		var actual = service.ensurePortrait(5L, 400);

		// then
		assertEquals(dto(base), actual.getNow(null));
		assertTrue(queuedJobs.isEmpty());
	}

	@Test
	void ensurePortrait_noBase_completesWhenGenerated() {
		// given
		var service = service(queuedJobs::add, 8);
		var anna = subject(5L, 150, 3, 1, observation(51L, ObservationKind.APPEARANCE, ObservationCategory.HAIR,
				"auburn hair", 50));
		givenReadyBook();
		givenStyleAndSetting();
		when(imageClient.model()).thenReturn(MODEL);
		givenGeneration(anna, input(List.of(new Trait(ObservationCategory.HAIR, "auburn hair", false, false)),
				List.of()), "woman", "char_5_1_0.png");

		// when
		var actual = service.ensurePortrait(5L, 100);

		// then
		assertFalse(actual.isDone());
		runQueuedJobs();
		assertEquals(dto(rows.get(100L)), actual.getNow(null));
		assertEquals(PortraitStatus.READY, actual.getNow(null).getStatus());
	}

	@Test
	void ensurePortrait_slotAlreadyRunning_completesWithThatJob() {
		// given
		var service = service(queuedJobs::add, 8);
		var anna = subject(5L, 150, 3, 1, observation(51L, ObservationKind.APPEARANCE, ObservationCategory.HAIR,
				"auburn hair", 50));
		givenReadyBook();
		givenStyleAndSetting();
		when(imageClient.model()).thenReturn(MODEL);
		givenGeneration(anna, input(List.of(new Trait(ObservationCategory.HAIR, "auburn hair", false, false)),
				List.of()), "woman", "char_5_1_0.png");
		service.requestPortrait(5L, null);

		// when
		var actual = service.ensurePortrait(5L, 100);

		// then
		assertEquals(1, rows.size());
		assertFalse(actual.isDone());
		runQueuedJobs();
		assertEquals(PortraitStatus.READY, actual.getNow(null).getStatus());
	}

	@Test
	void ensurePortrait_lookWhileBaseGenerating_waitsForBaseThenQueuesLook() {
		// given
		var service = service(queuedJobs::add, 8);
		var anna = subject(5L, 150, 3, 1,
				observation(51L, ObservationKind.APPEARANCE, ObservationCategory.HAIR, "auburn hair", 50),
				observation(52L, ObservationKind.CLOTHING, ObservationCategory.OUTERWEAR, "grey coat", 500));
		givenSubject(anna);
		givenReadyBook();
		givenStyleAndSetting();
		var traits = List.of(new Trait(ObservationCategory.HAIR, "auburn hair", false, false));
		when(descriptionClient.describe(input(traits,
				List.of(new Trait(ObservationCategory.OUTERWEAR, "grey coat", false, true))))).thenReturn(
				new ExtractionResponse<>(new PortraitDescription("woman", List.of()), DESCRIPTION_USAGE));
		when(descriptionClient.describe(input(traits,
				List.of(new Trait(ObservationCategory.OUTERWEAR, "grey coat", false, false))))).thenReturn(
				new ExtractionResponse<>(new PortraitDescription("woman in grey coat", List.of()), DESCRIPTION_USAGE));
		when(imageClient.generate(PortraitPrompts.base(STYLE, "woman"))).thenReturn(image());
		when(imageClient.model()).thenReturn(MODEL);
		when(imageStorage.store(BOOK_ID, 5L, 1, 0, BYTES, "image/png")).thenReturn("char_5_1_0.png");
		when(imageStorage.read(BOOK_ID, "char_5_1_0.png")).thenReturn(BYTES);
		when(imageClient.edit(PortraitPrompts.look(STYLE, "woman in grey coat"), new SourceImage(BYTES, "image/png")))
				.thenReturn(image());
		when(imageStorage.store(BOOK_ID, 5L, 1, 500, BYTES, "image/png")).thenReturn("char_5_1_500.png");
		service.requestPortrait(5L, null);

		// when
		var actual = service.ensurePortrait(5L, 800);

		// then
		runQueuedJobs();
		assertFalse(actual.isDone());
		runQueuedJobs();
		var look = actual.getNow(null);
		assertEquals(dto(rows.get(101L)), look);
		assertEquals(List.of(PortraitKind.LOOK, PortraitStatus.READY, 500, 100L),
				List.of(look.getKind(), look.getStatus(), look.getStoryOffset(), look.getParentId()));
	}

	@Test
	void ensurePortrait_generationFails_completesWithFailedPortrait() {
		// given
		var service = service(queuedJobs::add, 8);
		givenSubject(subject(5L, 150, 3, 1));
		givenReadyBook();
		when(styleRepository.findFirstByOrderByIdAsc()).thenReturn(Optional.empty());

		// when
		var actual = service.ensurePortrait(5L, 100);
		runQueuedJobs();

		// then
		assertEquals(PortraitStatus.FAILED, actual.getNow(null).getStatus());
	}

	@Test
	void ensurePortrait_bookNotExtracted_shouldThrowException() {
		// given
		var service = service(queuedJobs::add, 8);
		givenSubject(subject(5L, 150, 3, 1));
		book.setStatus(BookStatus.EXTRACTING_SCENES);
		when(bookRepository.findById(BOOK_ID)).thenReturn(Optional.of(book));

		// when / then
		assertThrows(ConflictException.class, () -> service.ensurePortrait(5L, 100));
		assertTrue(rows.isEmpty());
	}

	@Test
	void edit_readyPortrait_queuesNextVersionWithUserChange() {
		// given
		var service = service(queuedJobs::add, 8);
		givenReadyBook();
		var source = row(5L, PortraitKind.BASE, PortraitStatus.READY, 0, 1);
		source.setDescription("woman");
		row(5L, PortraitKind.EDIT, PortraitStatus.FAILED, 0, 2);
		givenStyle();
		when(imageStorage.read(BOOK_ID, source.getFileName())).thenReturn(SOURCE_BYTES);
		when(imageClient.edit(PortraitPrompts.edit(STYLE, "add a straw bonnet"),
				new SourceImage(SOURCE_BYTES, "image/png"))).thenReturn(image());
		when(imageClient.model()).thenReturn(MODEL);
		when(imageStorage.store(BOOK_ID, 5L, 3, 0, BYTES, "image/png")).thenReturn("char_5_3_0.png");

		// when
		var queued = service.edit(source.getId(), "  add a straw bonnet ");
		runQueuedJobs();

		// then
		assertEquals(3, queued.getVersion());
		assertEquals(new Snapshot(5L, PortraitKind.EDIT, PortraitStatus.READY, 0, 3, source.getId(), 1L,
				"woman\nUser change: add a straw bonnet", "add a straw bonnet", false, "char_5_3_0.png", "image/png",
				MODEL, 100, 1000, IMAGE_COST, null), snapshot(rows.get(queued.getId())));
		verify(descriptionClient, never()).describe(any());
		verify(bookRepository).addPortraitUsage(BOOK_ID, 0, 0, new BigDecimal("0.000000"), IMAGE_COST);
	}

	@Test
	void edit_portraitNotReady_shouldThrowException() {
		// given
		var service = service(queuedJobs::add, 8);
		givenReadyBook();
		var source = row(5L, PortraitKind.BASE, PortraitStatus.FAILED, 0, 1);

		// when / then
		assertThrows(ConflictException.class, () -> service.edit(source.getId(), "add a hat"));
	}

	@Test
	void edit_archivedBook_shouldThrowException() {
		// given
		var service = service(queuedJobs::add, 8);
		givenArchivedBook();
		var source = row(5L, PortraitKind.BASE, PortraitStatus.READY, 0, 1);

		// when / then
		assertThrows(ConflictException.class, () -> service.edit(source.getId(), "add a hat"));
		assertTrue(queuedJobs.isEmpty());
	}

	@Test
	void edit_unknownPortrait_shouldThrowException() {
		var service = service(queuedJobs::add, 8);

		assertThrows(ResourceNotFoundException.class, () -> service.edit(42L, "add a hat"));
	}

	@Test
	void runJob_noStyle_marksPortraitFailed() {
		// given
		var service = service(queuedJobs::add, 8);
		givenReadyBook();
		var source = row(5L, PortraitKind.BASE, PortraitStatus.READY, 0, 1);
		when(styleRepository.findFirstByOrderByIdAsc()).thenReturn(Optional.empty());

		// when
		var queued = service.edit(source.getId(), "add a hat");
		runQueuedJobs();

		// then
		var edit = rows.get(queued.getId());
		assertEquals(PortraitStatus.FAILED, edit.getStatus());
		assertEquals("IllegalStateException: No image style is configured", edit.getErrorMessage());
	}

	@Test
	void runJob_saveFails_deletesStoredFile() {
		// given
		var service = service(queuedJobs::add, 8);
		givenReadyBook();
		var source = row(5L, PortraitKind.BASE, PortraitStatus.READY, 0, 1);
		givenStyle();
		when(imageStorage.read(BOOK_ID, source.getFileName())).thenReturn(SOURCE_BYTES);
		when(imageClient.edit(PortraitPrompts.edit(STYLE, "add a hat"), new SourceImage(SOURCE_BYTES, "image/png")))
				.thenReturn(image());
		when(imageClient.model()).thenReturn(MODEL);
		when(imageStorage.store(BOOK_ID, 5L, 2, 0, BYTES, "image/png")).thenReturn("char_5_2_0.png");
		var queued = service.edit(source.getId(), "add a hat");
		failReadySave = true;

		// when
		runQueuedJobs();

		// then
		verify(imageStorage).delete(BOOK_ID, "char_5_2_0.png");
		assertEquals(PortraitStatus.FAILED, rows.get(queued.getId()).getStatus());
		verify(bookRepository, never()).addPortraitUsage(anyLong(), anyLong(), anyLong(), any(), any());
	}

	@Test
	void getPortraits_listsVersions() {
		// given
		var service = service(queuedJobs::add, 8);
		var base = row(5L, PortraitKind.BASE, PortraitStatus.READY, 0, 1);
		var pending = row(5L, PortraitKind.LOOK, PortraitStatus.PENDING, 500, 1);
		when(characterRepository.existsById(5L)).thenReturn(true);
		when(portraitRepository.findAllByCharacterIdOrderByStoryOffsetAscVersionAsc(5L)).thenReturn(List.of(base,
				pending));

		// when
		var actual = service.getPortraits(5L);

		// then
		assertEquals(List.of(dto(base), dto(pending)), actual);
		assertEquals("/api/portraits/" + base.getId() + "/image", actual.getFirst().getImageUrl());
		assertNull(actual.get(1).getImageUrl());
	}

	@Test
	void getPortraits_unknownCharacter_shouldThrowException() {
		var service = service(queuedJobs::add, 8);
		when(characterRepository.existsById(5L)).thenReturn(false);

		assertThrows(ResourceNotFoundException.class, () -> service.getPortraits(5L));
	}

	@Test
	void getImage_readyPortrait_returnsStoredBytes() {
		// given
		var service = service(queuedJobs::add, 8);
		var base = row(5L, PortraitKind.BASE, PortraitStatus.READY, 0, 1);
		when(imageStorage.read(BOOK_ID, base.getFileName())).thenReturn(BYTES);

		// when
		var actual = service.getImage(base.getId());

		// then
		assertEquals(new PortraitImage(BYTES, "image/png"), actual);
	}

	@Test
	void getImage_portraitNotReady_shouldThrowException() {
		var service = service(queuedJobs::add, 8);
		var pending = row(5L, PortraitKind.BASE, PortraitStatus.PENDING, 0, 1);

		assertThrows(ResourceNotFoundException.class, () -> service.getImage(pending.getId()));
	}

	private void givenArchivedBook() {
		doThrow(new ConflictException("Book 1 is archived")).when(archivedBookGuard).requireNotArchived(BOOK_ID);
	}

	private PortraitServiceImpl service(Executor executor, int eagerCount) {
		var anthropic = new AnthropicProperties("key", "https://api.anthropic.com", "claude-haiku-5-5", 32000,
				new AnthropicProperties.Effort("medium", "low"), Duration.ofMinutes(1), 0,
				new AnthropicProperties.Pricing(new BigDecimal("1.00"), new BigDecimal("5.00"), 100_000,
						new BigDecimal("1.00"), new BigDecimal("5.00")));
		var image = new ImageProperties("key", "https://example.test", MODEL, "3:4", Duration.ofMinutes(1), 1,
				new ImageProperties.Pricing(new BigDecimal("0.30"), new BigDecimal("30.00")));
		return new PortraitServiceImpl(portraitRepository, styleRepository, bookRepository, characterRepository,
				settingRepository, subjectLoader, descriptionClient, imageClient, imageStorage,
				new CostCalculator(anthropic), archivedBookGuard, image, new PortraitProperties(eagerCount, 2), executor);
	}

	/**
	 * The fake rows answer whatever slot or id the service asks for, so these stubs match any argument and are
	 * lenient: not every test touches every query.
	 */
	private void givenPortraitRows() {
		lenient().when(portraitRepository.save(any(CharacterPortrait.class))).thenAnswer(invocation -> {
			var portrait = invocation.getArgument(0, CharacterPortrait.class);
			if (failReadySave && portrait.getStatus() == PortraitStatus.READY) {
				throw new IllegalStateException("db down");
			}
			if (portrait.getId() == null) {
				portrait.setId(nextId++);
			}
			rows.put(portrait.getId(), portrait);
			return portrait;
		});
		lenient().when(portraitRepository.findById(anyLong()))
				.thenAnswer(invocation -> Optional.ofNullable(rows.get(invocation.<Long>getArgument(0))));
		lenient().when(portraitRepository.findAllById(anyIterable())).thenAnswer(invocation -> {
			var ids = new ArrayList<Long>();
			invocation.<Iterable<Long>>getArgument(0).forEach(ids::add);
			return ids.stream().map(rows::get).filter(Objects::nonNull).toList();
		});
		lenient().when(portraitRepository.findFirstByCharacterIdAndStoryOffsetOrderByVersionDesc(anyLong(), anyInt()))
				.thenAnswer(invocation -> newestRow(invocation.getArgument(0), invocation.getArgument(1), null));
		lenient().when(portraitRepository.findFirstByCharacterIdAndStoryOffsetAndStatusOrderByVersionDesc(anyLong(),
				anyInt(), any())).thenAnswer(invocation -> newestRow(invocation.getArgument(0),
				invocation.getArgument(1), invocation.getArgument(2)));
	}

	private Optional<CharacterPortrait> newestRow(Long characterId, int storyOffset, PortraitStatus status) {
		return rows.values().stream()
				.filter(row -> row.getCharacterId().equals(characterId) && row.getStoryOffset() == storyOffset)
				.filter(row -> status == null || row.getStatus() == status)
				.max(Comparator.comparingInt(CharacterPortrait::getVersion));
	}

	private CharacterPortrait row(Long characterId, PortraitKind kind, PortraitStatus status, int storyOffset,
								  int version) {
		var portrait = CharacterPortrait.builder().id(nextId++).bookId(BOOK_ID).characterId(characterId).kind(kind)
				.status(status).storyOffset(storyOffset).version(version)
				.fileName(status == PortraitStatus.READY
						? "char_" + characterId + "_" + version + "_" + storyOffset + ".png" : null)
				.mimeType(status == PortraitStatus.READY ? "image/png" : null)
				.build();
		rows.put(portrait.getId(), portrait);
		return portrait;
	}

	private void runQueuedJobs() {
		var jobs = List.copyOf(queuedJobs);
		queuedJobs.clear();
		jobs.forEach(Runnable::run);
	}

	private void givenReadyBook() {
		when(bookRepository.findById(BOOK_ID)).thenReturn(Optional.of(book));
	}

	private void givenSubject(PortraitSubject subject) {
		when(subjectLoader.load(subject.characterId())).thenReturn(subject);
	}

	private void givenStyle() {
		when(styleRepository.findFirstByOrderByIdAsc()).thenReturn(Optional.of(ImageStyle.builder().id(1L)
				.name("default").prompt(STYLE).build()));
	}

	private void givenStyleAndSetting() {
		givenStyle();
		when(settingRepository.findById(BOOK_ID)).thenReturn(Optional.of(BookSetting.builder().bookId(BOOK_ID)
				.realism(SETTING.realism()).period(SETTING.period()).region(SETTING.region())
				.clothingNorms(SETTING.clothingNorms()).promptLine(SETTING.promptLine()).build()));
	}

	private void givenGeneration(PortraitSubject subject, PortraitDescriptionInput input, String description,
								 String fileName) {
		givenSubject(subject);
		when(descriptionClient.describe(input)).thenReturn(new ExtractionResponse<>(
				new PortraitDescription(" " + description + " ", List.of("invented")), DESCRIPTION_USAGE));
		when(imageClient.generate(PortraitPrompts.base(STYLE, description))).thenReturn(image());
		when(imageStorage.store(BOOK_ID, subject.characterId(), 1, 0, BYTES, "image/png")).thenReturn(fileName);
	}

	private static PortraitDescriptionInput input(List<Trait> appearance, List<Trait> clothing) {
		return new PortraitDescriptionInput(CharacterSex.FEMALE, appearance, clothing, List.of(), SETTING);
	}

	private static GeneratedImage image() {
		return new GeneratedImage(BYTES, "image/png", 100, 1000);
	}

	private static PortraitSubject subject(Long characterId, int baseOffset, int scenes, int speakingScenes,
										   CharacterObservation... observations) {
		return new PortraitSubject(characterId, BOOK_ID, CharacterSex.FEMALE, List.of(observations), baseOffset,
				scenes, speakingScenes, SceneBoundaries.NONE);
	}

	private static CharacterObservation observation(Long id, ObservationKind kind, ObservationCategory category,
													String description, Integer startOffset) {
		return CharacterObservation.builder().id(id).kind(kind).category(category).description(description)
				.quote(description).startOffset(startOffset).build();
	}

	private static Snapshot readyBase(Long characterId, String description, String fileName, boolean invented) {
		return new Snapshot(characterId, PortraitKind.BASE, PortraitStatus.READY, 0, 1, null, 1L, description, null,
				invented, fileName, "image/png", MODEL, 100, 1000, DESCRIPTION_COST.add(IMAGE_COST), null);
	}

	private List<Snapshot> snapshots() {
		return rows.values().stream().map(PortraitServiceImplTest::snapshot).toList();
	}

	private static Snapshot snapshot(CharacterPortrait portrait) {
		return new Snapshot(portrait.getCharacterId(), portrait.getKind(), portrait.getStatus(),
				portrait.getStoryOffset(), portrait.getVersion(), portrait.getParentId(), portrait.getStyleId(),
				portrait.getDescription(), portrait.getUserPrompt(), portrait.isInvented(), portrait.getFileName(),
				portrait.getMimeType(), portrait.getModel(), portrait.getInputTokens(), portrait.getOutputTokens(),
				portrait.getCostUsd(), portrait.getErrorMessage());
	}

	private static PortraitDto dto(CharacterPortrait portrait) {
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
				.build();
	}

	private record Snapshot(Long characterId, PortraitKind kind, PortraitStatus status, int storyOffset, int version,
							Long parentId, Long styleId, String description, String userPrompt, boolean invented,
							String fileName, String mimeType, String model, long inputTokens, long outputTokens,
							BigDecimal costUsd, String errorMessage) {
	}
}
