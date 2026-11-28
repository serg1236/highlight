package com.highlight.service.support;

import com.highlight.entity.*;
import com.highlight.exception.ResourceNotFoundException;
import com.highlight.repository.BookCharacterRepository;
import com.highlight.repository.BookSceneRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PortraitSubjectLoaderTest {

	private static final Long BOOK_ID = 1L;

	/**
	 * Only the first scene has an end offset.
	 */
	private static final SceneBoundaries SCENE_ENDS = new SceneBoundaries(List.of(200));

	@Mock
	private BookCharacterRepository characterRepository;

	@Mock
	private BookSceneRepository sceneRepository;

	@InjectMocks
	private PortraitSubjectLoader loader;

	private BookCharacter anna;

	private BookCharacter tom;

	private BookCharacter mary;

	private CharacterObservation hair;

	private List<BookScene> scenes;

	@BeforeEach
	void setUp() {
		anna = BookCharacter.builder().id(5L).bookId(BOOK_ID).canonicalName("Anna").sex(CharacterSex.FEMALE)
				.firstOffset(12).build();
		hair = CharacterObservation.builder().id(9L).kind(ObservationKind.APPEARANCE)
				.category(ObservationCategory.HAIR).description("red hair").quote("red hair").startOffset(12).build();
		anna.addObservation(hair);
		tom = BookCharacter.builder().id(6L).bookId(BOOK_ID).canonicalName("Tom").sex(CharacterSex.MALE)
				.firstOffset(300).build();
		mary = BookCharacter.builder().id(7L).bookId(BOOK_ID).canonicalName("Mary").build();
		var first = scene(0, 100, 200, presence(anna, false));
		var second = scene(1, null, null, presence(anna, true), presence(tom, true));
		var third = scene(2, 400, null, presence(anna, true), presence(tom, false));
		scenes = List.of(first, second, third);
	}

	@Test
	void loadBook_countsScenesAndFindsBaseOffset() {
		// given
		when(sceneRepository.findAllByBookIdOrderBySceneIndex(BOOK_ID)).thenReturn(scenes);
		when(characterRepository.findAllByBookIdOrderByFirstOffsetAscIdAsc(BOOK_ID)).thenReturn(List.of(anna, tom,
				mary));
		var expected = List.of(
				new PortraitSubject(5L, BOOK_ID, CharacterSex.FEMALE, List.of(hair), 200, 3, 2, SCENE_ENDS),
				new PortraitSubject(6L, BOOK_ID, CharacterSex.MALE, List.of(), 400, 2, 1, SCENE_ENDS),
				new PortraitSubject(7L, BOOK_ID, CharacterSex.UNDEFINED, List.of(), 0, 0, 0, SCENE_ENDS));

		// when
		var actual = loader.loadBook(BOOK_ID);

		// then
		assertEquals(expected, actual);
	}

	@Test
	void load_singleCharacter() {
		// given
		when(characterRepository.findById(5L)).thenReturn(Optional.of(anna));
		when(sceneRepository.findAllByBookIdOrderBySceneIndex(BOOK_ID)).thenReturn(scenes);

		// when
		var actual = loader.load(5L);

		// then
		assertEquals(new PortraitSubject(5L, BOOK_ID, CharacterSex.FEMALE, List.of(hair), 200, 3, 2, SCENE_ENDS), actual);
	}

	@Test
	void loadBook_noSceneOrObservationOffset_baseOffsetFallsBackToFirstOffset() {
		// given
		when(sceneRepository.findAllByBookIdOrderBySceneIndex(BOOK_ID)).thenReturn(List.of(scene(0, null, null,
				presence(tom, true))));
		when(characterRepository.findAllByBookIdOrderByFirstOffsetAscIdAsc(BOOK_ID)).thenReturn(List.of(tom));

		// when
		var actual = loader.loadBook(BOOK_ID);

		// then
		assertEquals(List.of(new PortraitSubject(6L, BOOK_ID, CharacterSex.MALE, List.of(), 300, 1, 1, SceneBoundaries.NONE)), actual);
	}

	@Test
	void load_unknownCharacter_shouldThrowException() {
		when(characterRepository.findById(8L)).thenReturn(Optional.empty());

		assertThrows(ResourceNotFoundException.class, () -> loader.load(8L));
	}

	private static BookScene scene(int index, Integer start, Integer end, SceneCharacter... presences) {
		var scene = BookScene.builder().id((long) index).bookId(BOOK_ID).sceneIndex(index).startOffset(start)
				.endOffset(end).summary("s").build();
		List.of(presences).forEach(scene::addCharacter);
		return scene;
	}

	private static SceneCharacter presence(BookCharacter character, boolean speaks) {
		return SceneCharacter.builder().character(character).speaks(speaks).build();
	}
}
