package com.highlight.voice.controller;

import com.highlight.controller.GlobalExceptionHandler;
import com.highlight.exception.ConflictException;
import com.highlight.exception.ResourceNotFoundException;
import com.highlight.voice.ai.VoiceCastingException;
import com.highlight.voice.ai.VoiceLibraryException;
import com.highlight.voice.dto.AudioClipContent;
import com.highlight.voice.dto.CharacterVoiceDto;
import com.highlight.voice.service.CharacterVoiceService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(classes = {CharacterVoiceController.class, GlobalExceptionHandler.class,
		CharacterVoiceControllerTest.TestConfig.class})
@AutoConfigureMockMvc
class CharacterVoiceControllerTest {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private static final CharacterVoiceDto VOICE = CharacterVoiceDto.builder().voiceId("acc-1").name("Pete")
			.description("An old sea dog.").reason("Fits.").prompt("deeper")
			.sampleUrl("/api/characters/5/voice/sample?v=acc-1").build();

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private CharacterVoiceService characterVoiceService;

	@Test
	void choose_withPrompt_returnsVoice() throws Exception {
		// given
		when(characterVoiceService.choose(5L, "deeper")).thenReturn(VOICE);

		// when / then
		mockMvc.perform(post("/api/characters/5/voice").contentType(MediaType.APPLICATION_JSON)
						.content("{\"prompt\":\"deeper\"}"))
				.andExpect(status().isOk())
				.andExpect(content().json(JSON.writeValueAsString(VOICE), JsonCompareMode.STRICT));
	}

	@Test
	void choose_withoutBody_choosesFromBook() throws Exception {
		// given
		when(characterVoiceService.choose(5L, null)).thenReturn(VOICE);

		// when / then
		mockMvc.perform(post("/api/characters/5/voice"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.voiceId").value("acc-1"));
	}

	@Test
	void choose_promptTooLong_badRequest() throws Exception {
		// when / then
		mockMvc.perform(post("/api/characters/5/voice").contentType(MediaType.APPLICATION_JSON)
						.content("{\"prompt\":\"" + "a".repeat(501) + "\"}"))
				.andExpect(status().isBadRequest());
		verify(characterVoiceService, never()).choose(anyLong(), any());
	}

	@Test
	void choose_notConfigured_conflict() throws Exception {
		// given
		when(characterVoiceService.choose(5L, null)).thenThrow(new ConflictException("Choosing voices is off"));

		// when / then
		mockMvc.perform(post("/api/characters/5/voice"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.detail").value("Choosing voices is off"));
	}

	@Test
	void choose_noVoiceFits_badGateway() throws Exception {
		// given
		when(characterVoiceService.choose(5L, null)).thenThrow(new VoiceCastingException("No library voice fits"));

		// when / then
		mockMvc.perform(post("/api/characters/5/voice"))
				.andExpect(status().isBadGateway())
				.andExpect(jsonPath("$.detail").value("No library voice fits"));
	}

	@Test
	void choose_libraryFails_badGateway() throws Exception {
		// given
		when(characterVoiceService.choose(5L, null)).thenThrow(new VoiceLibraryException("ElevenLabs down"));

		// when / then
		mockMvc.perform(post("/api/characters/5/voice"))
				.andExpect(status().isBadGateway());
	}

	@Test
	void delete_noContent() throws Exception {
		// when / then
		mockMvc.perform(delete("/api/characters/5/voice"))
				.andExpect(status().isNoContent());
		verify(characterVoiceService).delete(5L);
	}

	@Test
	void delete_unknownCharacter_notFound() throws Exception {
		// given
		doThrow(new ResourceNotFoundException("Character 5 not found")).when(characterVoiceService).delete(5L);

		// when / then
		mockMvc.perform(delete("/api/characters/5/voice"))
				.andExpect(status().isNotFound());
	}

	@Test
	void getSample_returnsCachedAudio() throws Exception {
		// given
		var audio = "mp3".getBytes(StandardCharsets.UTF_8);
		when(characterVoiceService.sample(5L)).thenReturn(new AudioClipContent(audio, "audio/mpeg"));

		// when / then
		mockMvc.perform(get("/api/characters/5/voice/sample").param("v", "acc-1"))
				.andExpect(status().isOk())
				.andExpect(content().contentType("audio/mpeg"))
				.andExpect(header().string("Cache-Control", "max-age=31536000, public, immutable"))
				.andExpect(content().bytes(audio));
	}

	@Test
	void getSample_noVoice_notFound() throws Exception {
		// given
		when(characterVoiceService.sample(5L)).thenThrow(new ResourceNotFoundException("Character 5 has no voice"));

		// when / then
		mockMvc.perform(get("/api/characters/5/voice/sample"))
				.andExpect(status().isNotFound());
	}

	@Configuration
	@EnableWebMvc
	static class TestConfig {
	}
}
