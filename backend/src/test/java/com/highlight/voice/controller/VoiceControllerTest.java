package com.highlight.voice.controller;

import com.highlight.controller.GlobalExceptionHandler;
import com.highlight.exception.ConflictException;
import com.highlight.exception.ResourceNotFoundException;
import com.highlight.voice.dto.AudioClipContent;
import com.highlight.voice.dto.NarrationDto;
import com.highlight.voice.dto.NarrationSegmentDto;
import com.highlight.voice.dto.NarrationStatus;
import com.highlight.voice.dto.SegmentKind;
import com.highlight.voice.dto.SegmentStatus;
import com.highlight.voice.service.NarrationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Configuration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(classes = {VoiceController.class, GlobalExceptionHandler.class, VoiceControllerTest.TestConfig.class})
@AutoConfigureMockMvc
class VoiceControllerTest {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private NarrationService narrationService;

	@Test
	void getNarration_returnsSegments() throws Exception {
		// given
		var narration = narration(NarrationStatus.READY, SegmentStatus.READY, "/api/audio-clips/7?v=abcdef12");
		when(narrationService.get(100L)).thenReturn(narration);

		// when / then
		mockMvc.perform(get("/api/comics/100/narration"))
				.andExpect(status().isOk())
				.andExpect(content().json(JSON.writeValueAsString(narration), JsonCompareMode.STRICT));
	}

	@Test
	void getNarration_comicNotReady_conflict() throws Exception {
		// given
		when(narrationService.get(100L)).thenThrow(new ConflictException("Comic 100 is DRAWING_PANELS"));

		// when / then
		mockMvc.perform(get("/api/comics/100/narration"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.detail").value("Comic 100 is DRAWING_PANELS"));
	}

	@Test
	void prepareNarration_accepted() throws Exception {
		// given
		var narration = narration(NarrationStatus.GENERATING, SegmentStatus.PENDING, null);
		when(narrationService.prepare(100L)).thenReturn(narration);

		// when / then
		mockMvc.perform(post("/api/comics/100/narration"))
				.andExpect(status().isAccepted())
				.andExpect(content().json(JSON.writeValueAsString(narration), JsonCompareMode.STRICT));
	}

	@Test
	void prepareNarration_unknownComic_notFound() throws Exception {
		// given
		when(narrationService.prepare(999L)).thenThrow(new ResourceNotFoundException("Comic 999 not found"));

		// when / then
		mockMvc.perform(post("/api/comics/999/narration"))
				.andExpect(status().isNotFound());
	}

	@Test
	void getAudioClip_returnsBytesWithImmutableCache() throws Exception {
		// given
		var bytes = "mp3".getBytes(StandardCharsets.UTF_8);
		when(narrationService.getClipAudio(7L)).thenReturn(new AudioClipContent(bytes, "audio/mpeg"));

		// when / then
		mockMvc.perform(get("/api/audio-clips/7").param("v", "abcdef12"))
				.andExpect(status().isOk())
				.andExpect(content().contentType("audio/mpeg"))
				.andExpect(header().string("Cache-Control", "max-age=31536000, public, immutable"))
				.andExpect(content().bytes(bytes));
	}

	@Test
	void getAudioClip_notReady_notFound() throws Exception {
		// given
		when(narrationService.getClipAudio(7L)).thenThrow(new ResourceNotFoundException("Audio clip 7 not found"));

		// when / then
		mockMvc.perform(get("/api/audio-clips/7"))
				.andExpect(status().isNotFound());
	}

	private static NarrationDto narration(NarrationStatus status, SegmentStatus segmentStatus, String audioUrl) {
		return NarrationDto.builder().comicId(100L).status(status).costUsd(new BigDecimal("0.0034"))
				.segments(List.of(NarrationSegmentDto.builder().clipId(7L).panelId(200L).panelIndex(0)
						.kind(SegmentKind.NARRATION).speakerName("Narrator").status(segmentStatus).audioUrl(audioUrl)
						.durationMs(audioUrl == null ? null : 1500).build()))
				.build();
	}

	@Configuration
	@EnableWebMvc
	static class TestConfig {
	}
}
