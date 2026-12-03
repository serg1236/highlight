package com.highlight.voice.service.impl;

import com.highlight.entity.BookCharacter;
import com.highlight.exception.ConflictException;
import com.highlight.exception.ResourceNotFoundException;
import com.highlight.repository.BookCharacterRepository;
import com.highlight.service.support.ArchivedBookGuard;
import com.highlight.service.support.ImageStorage;
import com.highlight.voice.ai.SpeechSynthesisClient;
import com.highlight.voice.ai.SynthesizedSpeech;
import com.highlight.voice.ai.VoiceCastingException;
import com.highlight.voice.config.VoiceProperties;
import com.highlight.voice.config.VoiceProperties.Voice;
import com.highlight.voice.dto.AudioClipContent;
import com.highlight.voice.dto.CharacterVoiceDto;
import com.highlight.voice.service.support.AiVoiceCaster;
import com.highlight.voice.service.support.CastingRequest;
import com.highlight.voice.service.support.NarrationSegments;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CharacterVoiceServiceImplTest {

	private static final Long BOOK_ID = 1L;

	private static final String MODEL = "eleven_v4";

	private static final byte[] AUDIO = "mp3".getBytes(StandardCharsets.UTF_8);

	private static final CastingRequest REPLACE = new CastingRequest(5L, "deeper", List.of(), true);

	@Mock
	private BookCharacterRepository characterRepository;

	@Mock
	private AiVoiceCaster aiVoiceCaster;

	@Mock
	private SpeechSynthesisClient speechClient;

	@Mock
	private ImageStorage storage;

	@Mock
	private ArchivedBookGuard archivedBookGuard;

	@Test
	void choose_voiceChosen_returnsIt() {
		// given
		var service = service("key", true);
		var taras = character(null);
		var cast = character("acc-1");
		cast.setVoiceName("Pete");
		cast.setVoiceReason("Fits.");
		cast.setVoicePrompt("deeper");
		when(characterRepository.findById(5L)).thenReturn(Optional.of(taras), Optional.of(cast));
		when(aiVoiceCaster.cast(BOOK_ID, List.of(REPLACE))).thenReturn(Map.of(5L, "acc-1"));
		var expected = CharacterVoiceDto.builder().voiceId("acc-1").name("Pete").reason("Fits.").prompt("deeper")
				.sampleUrl("/api/characters/5/voice/sample?v=acc-1").build();

		// when
		var actual = service.choose(5L, "deeper");

		// then
		assertEquals(expected, actual);
	}

	@Test
	void choose_noVoiceChosen_shouldThrowException() {
		// given
		var service = service("key", true);
		when(characterRepository.findById(5L)).thenReturn(Optional.of(character(null)));
		when(aiVoiceCaster.cast(BOOK_ID, List.of(REPLACE))).thenReturn(Map.of());

		// when
		var exception = assertThrows(VoiceCastingException.class, () -> service.choose(5L, "deeper"));

		// then
		assertEquals("No library voice fits Taras; try describing the voice differently", exception.getMessage());
	}

	@Test
	void choose_castingOff_shouldThrowException() {
		// given
		var service = service("key", false);

		// when / then
		assertThrows(ConflictException.class, () -> service.choose(5L, null));
	}

	@Test
	void choose_noApiKey_shouldThrowException() {
		// given
		var service = service(null, true);

		// when / then
		assertThrows(ConflictException.class, () -> service.choose(5L, null));
	}

	@Test
	void choose_archivedBook_shouldThrowException() {
		// given
		var service = service("key", true);
		when(characterRepository.findById(5L)).thenReturn(Optional.of(character(null)));
		givenArchivedBook();

		// when / then
		assertThrows(ConflictException.class, () -> service.choose(5L, null));
		verifyNoInteractions(aiVoiceCaster);
	}

	@Test
	void delete_archivedBook_keepsVoice() {
		// given
		var service = service("key", true);
		var character = withSample();
		when(characterRepository.findById(5L)).thenReturn(Optional.of(character));
		givenArchivedBook();

		// when / then
		assertThrows(ConflictException.class, () -> service.delete(5L));
		assertEquals("acc-1", character.getVoiceId());
		verifyNoInteractions(storage);
	}

	@Test
	void choose_unknownCharacter_shouldThrowException() {
		// given
		var service = service("key", true);
		when(characterRepository.findById(5L)).thenReturn(Optional.empty());

		// when / then
		assertThrows(ResourceNotFoundException.class, () -> service.choose(5L, null));
	}

	@Test
	void delete_clearsVoiceAndDetails() {
		// given
		var service = service("key", true);
		var taras = withSample();
		when(characterRepository.findById(5L)).thenReturn(Optional.of(taras));

		// when
		service.delete(5L);

		// then
		assertEquals(Arrays.asList(null, null, null, null), Arrays.asList(taras.getVoiceId(), taras.getVoiceName(),
				taras.getVoiceGreeting(), taras.getVoiceSampleFile()));
	}

	@Test
	void delete_withSample_deletesItsFile() {
		// given
		var service = service("key", true);
		when(characterRepository.findById(5L)).thenReturn(Optional.of(withSample()));

		// when
		service.delete(5L);

		// then
		verify(storage).delete(BOOK_ID, "char_5_voice_0a1b2c3d.mp3");
	}

	@Test
	void delete_withoutSample_touchesNoFile() {
		// given
		var service = service("key", true);
		when(characterRepository.findById(5L)).thenReturn(Optional.of(character("acc-1")));

		// when
		service.delete(5L);

		// then
		verifyNoInteractions(storage);
	}

	@Test
	void sample_stored_readsIt() {
		// given
		var service = service("key", true);
		when(characterRepository.findById(5L)).thenReturn(Optional.of(withSample()));
		when(storage.read(BOOK_ID, "char_5_voice_0a1b2c3d.mp3")).thenReturn(AUDIO);

		// when
		var actual = service.sample(5L);

		// then
		assertEquals(new AudioClipContent(AUDIO, "audio/mpeg"), actual);
		verify(speechClient, never()).synthesize(anyString(), anyString(), any());
	}

	@Test
	void sample_firstPlay_synthesizesGreetingAndStoresIt() {
		// given
		var service = service("key", true);
		var taras = character("acc-1");
		taras.setVoiceGreeting("Привіт! Мене звати Тарас.");
		when(characterRepository.findById(5L)).thenReturn(Optional.of(taras));
		givenSpeech("Привіт! Мене звати Тарас.");

		// when
		service.sample(5L);

		// then
		assertEquals(sampleName("Привіт! Мене звати Тарас.") + ".mp3", taras.getVoiceSampleFile());
	}

	@Test
	void sample_noGreeting_synthesizesDefaultGreeting() {
		// given
		var service = service("key", true);
		when(characterRepository.findById(5L)).thenReturn(Optional.of(character("acc-1")));
		givenSpeech("Hi! My name is Taras.");

		// when
		var actual = service.sample(5L);

		// then
		assertEquals(new AudioClipContent(AUDIO, "audio/mpeg"), actual);
	}

	@Test
	void sample_noVoice_shouldThrowException() {
		// given
		var service = service("key", true);
		when(characterRepository.findById(5L)).thenReturn(Optional.of(character(null)));

		// when / then
		assertThrows(ResourceNotFoundException.class, () -> service.sample(5L));
	}

	@Test
	void sample_notStoredAndNoApiKey_shouldThrowException() {
		// given
		var service = service(null, true);
		when(characterRepository.findById(5L)).thenReturn(Optional.of(character("acc-1")));

		// when / then
		assertThrows(ConflictException.class, () -> service.sample(5L));
	}

	private void givenArchivedBook() {
		doThrow(new ConflictException("Book 1 is archived")).when(archivedBookGuard).requireNotArchived(BOOK_ID);
	}

	private void givenSpeech(String text) {
		when(speechClient.synthesize("acc-1", text, null)).thenReturn(new SynthesizedSpeech(AUDIO, "audio/mpeg", 900,
				text.length()));
		when(speechClient.model()).thenReturn(MODEL);
		when(storage.store(BOOK_ID, sampleName(text), AUDIO, "audio/mpeg")).thenReturn(sampleName(text) + ".mp3");
	}

	private static String sampleName(String text) {
		return "char_5_voice_" + NarrationSegments.hash("acc-1", MODEL, null, text).substring(0, 8);
	}

	private CharacterVoiceServiceImpl service(String apiKey, boolean casting) {
		var properties = new VoiceProperties(apiKey, "http://localhost", MODEL, "mp3_44100_128",
				Duration.ofSeconds(10), 1, new VoiceProperties.Pricing(BigDecimal.ONE), "narrator",
				new VoiceProperties.Voices(List.of(new Voice("m1", "M1")), List.of(new Voice("f1", "F1")),
						List.of(new Voice("n1", "N1"))),
				new VoiceProperties.Casting(casting, "claude-sonnet-5-5", "medium", 20, 10, 25), "Hi! My name is %s.");
		return new CharacterVoiceServiceImpl(characterRepository, aiVoiceCaster, speechClient, storage, properties,
				archivedBookGuard);
	}

	private static BookCharacter withSample() {
		var taras = character("acc-1");
		taras.setVoiceName("Pete");
		taras.setVoiceGreeting("Hi!");
		taras.setVoiceSampleFile("char_5_voice_0a1b2c3d.mp3");
		return taras;
	}

	private static BookCharacter character(String voiceId) {
		return BookCharacter.builder().id(5L).bookId(BOOK_ID).canonicalName("Taras").voiceId(voiceId).build();
	}
}
