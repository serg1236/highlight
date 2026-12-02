package com.highlight.voice.service.support;

import com.highlight.ai.PortraitDescriptionInput.SettingSummary;
import com.highlight.entity.Book;
import com.highlight.entity.BookCharacter;
import com.highlight.entity.BookSetting;
import com.highlight.entity.CharacterAlias;
import com.highlight.entity.CharacterObservation;
import com.highlight.entity.CharacterSex;
import com.highlight.entity.ObservationCategory;
import com.highlight.entity.ObservationKind;
import com.highlight.entity.Realism;
import com.highlight.repository.BookCharacterRepository;
import com.highlight.repository.BookRepository;
import com.highlight.repository.BookSettingRepository;
import com.highlight.service.support.ImageStorage;
import com.highlight.voice.ai.CastingSubject;
import com.highlight.voice.ai.VoiceCastingInput;
import com.highlight.voice.service.support.VoiceCastingStore.CastingBatch;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class VoiceCastingStoreTest {

	private static final Long BOOK_ID = 1L;

	@Mock
	private BookRepository bookRepository;

	@Mock
	private BookSettingRepository settingRepository;

	@Mock
	private BookCharacterRepository characterRepository;

	@Mock
	private ImageStorage storage;

	@InjectMocks
	private VoiceCastingStore store;

	@Test
	void load_castsUncastAndReplacedCharactersAndExcludesOthersVoices() {
		// given
		var taras = character(5L, null);
		taras.addAlias(CharacterAlias.builder().alias("the colonel").build());
		taras.addObservation(observation(ObservationKind.APPEARANCE, "grey moustache", false));
		taras.addObservation(observation(ObservationKind.APPEARANCE, "bloody nose", true));
		taras.addObservation(observation(ObservationKind.ROLE, "Cossack colonel", false));
		taras.addObservation(observation(ObservationKind.CLOTHING, "red sharovary", false));
		var ostap = character(6L, "v6");
		var andriy = character(7L, "v7");
		var bohdan = character(8L, "v8");
		when(characterRepository.findAllByBookId(BOOK_ID)).thenReturn(List.of(taras, ostap, andriy, bohdan));
		when(bookRepository.findById(BOOK_ID)).thenReturn(Optional.of(Book.builder().id(BOOK_ID).language("uk")
				.build()));
		when(settingRepository.findById(BOOK_ID)).thenReturn(Optional.of(BookSetting.builder().bookId(BOOK_ID)
				.realism(Realism.REALISTIC).period("17th century").region("Ukraine").clothingNorms("sharovary")
				.promptLine("steppe").build()));
		var requests = List.of(
				new CastingRequest(5L, "  ", List.of("Turn around, son!"), false),
				new CastingRequest(7L, " deeper ", null, true),
				new CastingRequest(8L, null, List.of(), false),
				new CastingRequest(99L, null, List.of(), false));
		var expected = new CastingBatch(new VoiceCastingInput("uk",
				new SettingSummary(Realism.REALISTIC, "17th century", "Ukraine", "sharovary", "steppe"), List.of(
				new CastingSubject(5L, "Character 5", List.of("the colonel"), CharacterSex.MALE,
						List.of("grey moustache"), List.of("Cossack colonel"), List.of("Turn around, son!"), null),
				new CastingSubject(7L, "Character 7", List.of(), CharacterSex.MALE, List.of(), List.of(), List.of(),
						"deeper"))),
				Map.of(7L, "v7"), Set.of("v6", "v8"));

		// when
		var actual = store.load(BOOK_ID, requests);

		// then
		assertEquals(expected, actual);
	}

	@Test
	void load_noBookOrSetting_unknownContext() {
		// given
		var taras = character(5L, null);
		when(characterRepository.findAllByBookId(BOOK_ID)).thenReturn(List.of(taras));
		when(bookRepository.findById(BOOK_ID)).thenReturn(Optional.empty());
		when(settingRepository.findById(BOOK_ID)).thenReturn(Optional.empty());
		var expected = new CastingBatch(new VoiceCastingInput(null, null, List.of(new CastingSubject(5L,
				"Character 5", List.of(), CharacterSex.MALE, List.of(), List.of(), List.of(), null))), Map.of(),
				Set.of());

		// when
		var actual = store.load(BOOK_ID, List.of(new CastingRequest(5L, null, List.of(), false)));

		// then
		assertEquals(expected, actual);
	}

	@Test
	void assign_replacesVoiceAndItsDetails() {
		// given
		var taras = withOldVoice();
		when(characterRepository.findById(5L)).thenReturn(Optional.of(taras));
		var expected = Arrays.asList("acc-1", "Pete", "Old.", "Fits.", "deeper", "Привіт!", null);

		// when
		store.assign(5L, new CastVoice("acc-1", "Pete", "Old.", "Fits.", "deeper", "Привіт!"));

		// then
		assertEquals(expected, Arrays.asList(taras.getVoiceId(), taras.getVoiceName(), taras.getVoiceDescription(),
				taras.getVoiceReason(), taras.getVoicePrompt(), taras.getVoiceGreeting(), taras.getVoiceSampleFile()));
	}

	@Test
	void assign_oldSample_deletesItsFile() {
		// given
		when(characterRepository.findById(5L)).thenReturn(Optional.of(withOldVoice()));

		// when
		store.assign(5L, new CastVoice("acc-1", "Pete", null, null, null, null));

		// then
		verify(storage).delete(BOOK_ID, "char_5_voice_0a1b2c3d.mp3");
	}

	@Test
	void assign_characterDeleted_doesNothing() {
		// given
		when(characterRepository.findById(5L)).thenReturn(Optional.empty());

		// when
		store.assign(5L, new CastVoice("acc-1", "Pete", null, null, null, null));

		// then
		verifyNoInteractions(storage);
	}

	private static BookCharacter withOldVoice() {
		var taras = character(5L, "old");
		taras.setVoiceName("Old");
		taras.setVoiceReason("Was fine.");
		taras.setVoiceSampleFile("char_5_voice_0a1b2c3d.mp3");
		return taras;
	}

	private static BookCharacter character(Long id, String voiceId) {
		return BookCharacter.builder().id(id).bookId(BOOK_ID).canonicalName("Character " + id).sex(CharacterSex.MALE)
				.voiceId(voiceId).build();
	}

	private static CharacterObservation observation(ObservationKind kind, String description, boolean temporary) {
		return CharacterObservation.builder().kind(kind).category(ObservationCategory.OTHER).description(description)
				.quote("...").temporary(temporary).build();
	}
}
