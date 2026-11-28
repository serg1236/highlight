package com.highlight.controller;

import com.highlight.dto.PortraitDto;
import com.highlight.dto.PortraitImage;
import com.highlight.dto.PortraitRequestResult;
import com.highlight.entity.PortraitKind;
import com.highlight.entity.PortraitStatus;
import com.highlight.exception.ConflictException;
import com.highlight.exception.ResourceNotFoundException;
import com.highlight.service.PortraitService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(classes = {PortraitController.class, GlobalExceptionHandler.class,
		PortraitControllerTest.TestConfig.class})
@AutoConfigureMockMvc
class PortraitControllerTest {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private PortraitService portraitService;

	@Test
	void getPortraits_ok() throws Exception {
		// given
		var portraits = List.of(portrait(10L, PortraitStatus.READY), portrait(11L, PortraitStatus.PENDING));
		when(portraitService.getPortraits(5L)).thenReturn(portraits);

		// when / then
		mockMvc.perform(get("/api/characters/5/portraits"))
				.andExpect(status().isOk())
				.andExpect(content().json(JSON.writeValueAsString(portraits), JsonCompareMode.STRICT));
	}

	@Test
	void getPortraits_characterNotFound() throws Exception {
		when(portraitService.getPortraits(9L)).thenThrow(new ResourceNotFoundException("Character 9 not found"));

		mockMvc.perform(get("/api/characters/9/portraits"))
				.andExpect(status().isNotFound());
	}

	@Test
	void requestPortrait_existing_ok() throws Exception {
		// given
		var portrait = portrait(10L, PortraitStatus.READY);
		when(portraitService.requestPortrait(5L, null)).thenReturn(new PortraitRequestResult(portrait, false));

		// when / then
		mockMvc.perform(post("/api/characters/5/portraits"))
				.andExpect(status().isOk())
				.andExpect(content().json(JSON.writeValueAsString(portrait), JsonCompareMode.STRICT));
	}

	@Test
	void requestPortrait_queuedLook_accepted() throws Exception {
		// given
		var portrait = portrait(11L, PortraitStatus.PENDING);
		when(portraitService.requestPortrait(5L, 800)).thenReturn(new PortraitRequestResult(portrait, true));

		// when / then
		mockMvc.perform(post("/api/characters/5/portraits").param("offset", "800"))
				.andExpect(status().isAccepted())
				.andExpect(content().json(JSON.writeValueAsString(portrait), JsonCompareMode.STRICT));
	}

	@Test
	void requestPortrait_negativeOffset_badRequest() throws Exception {
		mockMvc.perform(post("/api/characters/5/portraits").param("offset", "-1"))
				.andExpect(status().isBadRequest());

		verifyNoInteractions(portraitService);
	}

	@Test
	void requestPortrait_bookNotReady_conflict() throws Exception {
		when(portraitService.requestPortrait(5L, null)).thenThrow(new ConflictException("Book 1 is EXTRACTING_SCENES"));

		mockMvc.perform(post("/api/characters/5/portraits"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.detail").value("Book 1 is EXTRACTING_SCENES"));
	}

	@Test
	void edit_accepted() throws Exception {
		// given
		var portrait = portrait(12L, PortraitStatus.PENDING);
		when(portraitService.edit(10L, "add a straw bonnet")).thenReturn(portrait);

		// when / then
		mockMvc.perform(post("/api/portraits/10/edits")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"prompt\":\"add a straw bonnet\"}"))
				.andExpect(status().isAccepted())
				.andExpect(content().json(JSON.writeValueAsString(portrait), JsonCompareMode.STRICT));
	}

	@ParameterizedTest
	@ValueSource(strings = {"{}", "{\"prompt\":\"  \"}"})
	void edit_blankPrompt_badRequest(String body) throws Exception {
		mockMvc.perform(post("/api/portraits/10/edits").contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isBadRequest());

		verify(portraitService, never()).edit(anyLong(), anyString());
	}

	@Test
	void edit_tooLongPrompt_badRequest() throws Exception {
		var body = "{\"prompt\":\"" + "a".repeat(501) + "\"}";

		mockMvc.perform(post("/api/portraits/10/edits").contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isBadRequest());

		verify(portraitService, never()).edit(anyLong(), anyString());
	}

	@Test
	void getImage_streamsBytesWithTypeAndCache() throws Exception {
		// given
		var bytes = "png".getBytes(StandardCharsets.UTF_8);
		when(portraitService.getImage(10L)).thenReturn(new PortraitImage(bytes, "image/png"));

		// when / then
		mockMvc.perform(get("/api/portraits/10/image"))
				.andExpect(status().isOk())
				.andExpect(content().contentType(MediaType.IMAGE_PNG))
				.andExpect(header().string("Cache-Control", "max-age=31536000, public, immutable"))
				.andExpect(content().bytes(bytes));
	}

	@Test
	void getImage_notReady_notFound() throws Exception {
		when(portraitService.getImage(11L)).thenThrow(new ResourceNotFoundException("Portrait 11 has no image"));

		mockMvc.perform(get("/api/portraits/11/image"))
				.andExpect(status().isNotFound());
	}

	private static PortraitDto portrait(Long id, PortraitStatus status) {
		return PortraitDto.builder()
				.id(id)
				.characterId(5L)
				.kind(PortraitKind.BASE)
				.status(status)
				.storyOffset(0)
				.version(1)
				.description("young woman, auburn hair")
				.costUsd(BigDecimal.ZERO)
				.imageUrl(status == PortraitStatus.READY ? "/api/portraits/" + id + "/image" : null)
				.build();
	}

	@Configuration
	@EnableWebMvc
	static class TestConfig {
	}
}
