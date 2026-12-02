package com.highlight.voice.service.support;

import com.highlight.entity.BookCharacter;
import com.highlight.entity.CharacterSex;
import com.highlight.repository.BookCharacterRepository;
import com.highlight.voice.config.VoiceProperties;
import com.highlight.voice.config.VoiceProperties.Voice;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class VoiceCasterTest {

	private static final Long BOOK_ID = 1L;

	@Mock
	private BookCharacterRepository characterRepository;

	private VoiceCaster caster;

	@BeforeEach
	void setUp() {
		caster = new VoiceCaster(characterRepository, properties(List.of(new Voice("n1", "N1"),
				new Voice("n2", "N2"))));
	}

	@Test
	void castVoices_allCast_keepsVoicesWithoutLoadingBook() {
		// given
		when(characterRepository.findAllById(List.of(5L, 6L))).thenReturn(List.of(character(5L, CharacterSex.MALE,
				"m2"), character(6L, CharacterSex.FEMALE, "f1")));

		// when
		var actual = caster.castVoices(BOOK_ID, List.of(5L, 6L, 5L));

		// then
		assertEquals(Map.of(5L, "m2", 6L, "f1"), actual);
		verify(characterRepository, never()).findAllByBookId(anyLong());
	}

	@Test
	void castVoices_newCharacters_picksLeastUsedVoiceOfTheirSex() {
		// given
		var bennet = character(7L, CharacterSex.MALE, null);
		var bingley = character(8L, CharacterSex.MALE, null);
		var jane = character(9L, CharacterSex.FEMALE, null);
		var stranger = character(10L, CharacterSex.UNDEFINED, null);
		var darcy = character(5L, CharacterSex.MALE, "m1");
		when(characterRepository.findAllById(List.of(8L, 7L, 9L, 10L))).thenReturn(List.of(bingley, bennet, jane,
				stranger));
		when(characterRepository.findAllByBookId(BOOK_ID)).thenReturn(List.of(darcy, bennet, bingley, jane,
				stranger));

		// when
		var actual = caster.castVoices(BOOK_ID, List.of(8L, 7L, 9L, 10L));

		// then
		assertEquals(Map.of(7L, "m2", 8L, "m1", 9L, "f1", 10L, "n1"), actual);
		assertEquals("m2", bennet.getVoiceId());
		assertEquals("m1", bingley.getVoiceId());
	}

	@Test
	void castVoices_newCharacter_savesPoolVoiceName() {
		// given
		var jane = character(9L, CharacterSex.FEMALE, null);
		when(characterRepository.findAllById(List.of(9L))).thenReturn(List.of(jane));
		when(characterRepository.findAllByBookId(BOOK_ID)).thenReturn(List.of(jane));

		// when
		caster.castVoices(BOOK_ID, List.of(9L));

		// then
		assertEquals("F1", jane.getVoiceName());
	}

	@Test
	void currentVoices_leavesOutCharactersNotCast() {
		// given
		when(characterRepository.findAllById(List.of(5L, 6L))).thenReturn(List.of(character(5L, CharacterSex.MALE,
				"m1"), character(6L, CharacterSex.FEMALE, null)));

		// when
		var actual = caster.currentVoices(List.of(5L, 6L));

		// then
		assertEquals(Map.of(5L, "m1"), actual);
	}

	@Test
	void voiceOfUnknown_sameNameSameVoice() {
		// when
		var first = caster.voiceOfUnknown(" Footman ");
		var second = caster.voiceOfUnknown("footman");

		// then
		assertEquals(first, second);
		assertEquals(List.of("n1", "n2").get(Math.floorMod("footman".hashCode(), 2)), first);
	}

	@Test
	void voiceOfUnknown_noNeutralVoices_returnsNull() {
		// given
		var disabled = new VoiceCaster(characterRepository, properties(List.of()));

		// when / then
		assertNull(disabled.voiceOfUnknown("Footman"));
	}

	@Test
	void narratorVoice() {
		assertEquals("narrator", caster.narratorVoice());
	}

	private static VoiceProperties properties(List<Voice> neutral) {
		return new VoiceProperties(null, "http://localhost", "eleven_v4", "mp3_44100_128", Duration.ofSeconds(10), 1,
				new VoiceProperties.Pricing(BigDecimal.ONE), "narrator",
				new VoiceProperties.Voices(List.of(new Voice("m1", "M1"), new Voice("m2", "M2")),
						List.of(new Voice("f1", "F1")), neutral),
				new VoiceProperties.Casting(true, "claude-sonnet-5-5", "medium", 20, 10, 25), "Hi! My name is %s.");
	}

	private static BookCharacter character(Long id, CharacterSex sex, String voiceId) {
		return BookCharacter.builder().id(id).bookId(BOOK_ID).canonicalName("c" + id).sex(sex).voiceId(voiceId)
				.build();
	}
}
