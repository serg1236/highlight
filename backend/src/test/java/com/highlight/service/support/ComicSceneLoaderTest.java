package com.highlight.service.support;

import com.highlight.ai.SceneOption;
import com.highlight.entity.*;
import com.highlight.exception.ResourceNotFoundException;
import com.highlight.repository.BookCharacterRepository;
import com.highlight.repository.BookSceneRepository;
import com.highlight.repository.BookSettingRepository;
import com.highlight.service.support.ComicScene.Member;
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
class ComicSceneLoaderTest {

	@Mock
	private BookSceneRepository sceneRepository;

	@Mock
	private BookCharacterRepository characterRepository;

	@Mock
	private BookSettingRepository settingRepository;

	@InjectMocks
	private ComicSceneLoader loader;

	private BookCharacter darcy;

	private BookCharacter jane;

	private BookScene ball;

	@BeforeEach
	void setUp() {
		darcy = BookCharacter.builder().id(5L).bookId(1L).canonicalName("Darcy").sex(CharacterSex.MALE).build();
		darcy.addAlias(CharacterAlias.builder().alias("Mr. Darcy").build());
		jane = BookCharacter.builder().id(7L).bookId(1L).canonicalName("Jane").sex(CharacterSex.FEMALE).build();
		ball = BookScene.builder().id(10L).bookId(1L).sceneIndex(3).startOffset(1000).endOffset(1100)
				.summary("A ball.").timeOfDay(TimeOfDay.EVENING)
				.location(BookLocation.builder().id(2L).name("Assembly rooms").visualDescription("a ballroom").build())
				.build();
		ball.addCharacter(SceneCharacter.builder().character(darcy).speaks(true).build());
		ball.addCharacter(SceneCharacter.builder().character(jane).speaks(false).build());
	}

	@Test
	void sceneOptions_listsScenesWithSpeakers() {
		// given
		var letter = BookScene.builder().id(11L).bookId(1L).sceneIndex(4).summary("A letter.").build();
		when(sceneRepository.findAllByBookIdOrderBySceneIndex(1L)).thenReturn(List.of(ball, letter));

		// when
		var actual = loader.sceneOptions(1L);

		// then
		assertEquals(List.of(
				new SceneOption(10L, 3, "Assembly rooms", TimeOfDay.EVENING, List.of("Darcy", "Jane"),
						List.of("Darcy"), "A ball."),
				new SceneOption(11L, 4, null, TimeOfDay.UNKNOWN, List.of(), List.of(), "A letter.")), actual);
	}

	@Test
	void load_detachesSceneCastBookCharactersAndSetting() {
		// given
		when(sceneRepository.findById(10L)).thenReturn(Optional.of(ball));
		when(characterRepository.findAllByBookIdOrderByFirstOffsetAscIdAsc(1L)).thenReturn(List.of(darcy, jane));
		when(settingRepository.findById(1L)).thenReturn(Optional.of(BookSetting.builder().bookId(1L)
				.promptLine("Regency England").build()));

		// when
		var actual = loader.load(10L);

		// then
		var darcyMember = new Member(5L, "Darcy", List.of("Mr. Darcy"), CharacterSex.MALE, true);
		var janeMember = new Member(7L, "Jane", List.of(), CharacterSex.FEMALE, false);
		assertEquals(new ComicScene(10L, 1L, 3, 1000, 1100, "A ball.", "Assembly rooms", "a ballroom",
				TimeOfDay.EVENING, List.of(darcyMember, janeMember),
				List.of(new Member(5L, "Darcy", List.of("Mr. Darcy"), CharacterSex.MALE, false), janeMember),
				"Regency England"), actual);
	}

	@Test
	void load_unknownScene_shouldThrowException() {
		when(sceneRepository.findById(99L)).thenReturn(Optional.empty());

		assertThrows(ResourceNotFoundException.class, () -> loader.load(99L));
	}
}
