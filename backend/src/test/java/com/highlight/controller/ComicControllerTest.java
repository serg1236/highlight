package com.highlight.controller;

import com.highlight.ai.ExtractionException;
import com.highlight.dto.*;
import com.highlight.entity.ComicStatus;
import com.highlight.entity.ImageStatus;
import com.highlight.exception.ConflictException;
import com.highlight.exception.InvalidRequestException;
import com.highlight.exception.NoMatchingSceneException;
import com.highlight.exception.ResourceNotFoundException;
import com.highlight.service.ComicService;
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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(classes = {ComicController.class, GlobalExceptionHandler.class, ComicControllerTest.TestConfig.class})
@AutoConfigureMockMvc
class ComicControllerTest {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private ComicService comicService;

	@Test
	void create_prompt_accepted() throws Exception {
		// given
		var request = ComicRequest.builder().prompt("first meeting").panelCount(4).build();
		var created = ComicCreatedDto.builder().comic(comic())
				.scene(SceneChoiceDto.builder().sceneId(10L).sceneIndex(3).summary("A ball.").reason("They meet.")
						.build())
				.alternatives(List.of()).build();
		when(comicService.create(1L, request)).thenReturn(created);

		// when / then
		mockMvc.perform(post("/api/books/1/comics").contentType(MediaType.APPLICATION_JSON)
						.content("{\"prompt\":\"first meeting\",\"panelCount\":4}"))
				.andExpect(status().isAccepted())
				.andExpect(content().json(JSON.writeValueAsString(created), JsonCompareMode.STRICT));
	}

	@ParameterizedTest
	@ValueSource(strings = {"{}", "{\"prompt\":\"  \"}", "{\"sceneId\":10,\"panelCount\":1}",
			"{\"sceneId\":10,\"panelCount\":11}"})
	void create_invalidRequest_badRequest(String body) throws Exception {
		mockMvc.perform(post("/api/books/1/comics").contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isBadRequest());

		verify(comicService, never()).create(anyLong(), any());
	}

	@Test
	void create_promptTooLong_badRequest() throws Exception {
		mockMvc.perform(post("/api/books/1/comics").contentType(MediaType.APPLICATION_JSON)
						.content("{\"prompt\":\"" + "x".repeat(501) + "\"}"))
				.andExpect(status().isBadRequest());
	}

	@Test
	void create_noMatchingScene_unprocessable() throws Exception {
		// given
		when(comicService.create(1L, ComicRequest.builder().prompt("dragons").build()))
				.thenThrow(new NoMatchingSceneException("No scene matches the prompt"));

		// when / then
		mockMvc.perform(post("/api/books/1/comics").contentType(MediaType.APPLICATION_JSON)
						.content("{\"prompt\":\"dragons\"}"))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.detail").value("No scene matches the prompt"));
	}

	@Test
	void create_selectionRefused_badGateway() throws Exception {
		// given
		when(comicService.create(1L, ComicRequest.builder().prompt("x").build()))
				.thenThrow(new ExtractionException("Model stopped with refusal"));

		// when / then
		mockMvc.perform(post("/api/books/1/comics").contentType(MediaType.APPLICATION_JSON)
						.content("{\"prompt\":\"x\"}"))
				.andExpect(status().isBadGateway());
	}

	@Test
	void create_bookNotReady_conflict() throws Exception {
		// given
		when(comicService.create(1L, ComicRequest.builder().sceneId(10L).build()))
				.thenThrow(new ConflictException("Book 1 is EXTRACTING_SCENES"));

		// when / then
		mockMvc.perform(post("/api/books/1/comics").contentType(MediaType.APPLICATION_JSON)
						.content("{\"sceneId\":10}"))
				.andExpect(status().isConflict());
	}

	@Test
	void getComics_ok() throws Exception {
		// given
		var comics = List.of(comic());
		when(comicService.getComics(1L)).thenReturn(comics);

		// when / then
		mockMvc.perform(get("/api/books/1/comics"))
				.andExpect(status().isOk())
				.andExpect(content().json(JSON.writeValueAsString(comics), JsonCompareMode.STRICT));
	}

	@Test
	void getComic_unknown_notFound() throws Exception {
		// given
		when(comicService.getComic(9L)).thenThrow(new ResourceNotFoundException("Comic 9 not found"));

		// when / then
		mockMvc.perform(get("/api/comics/9")).andExpect(status().isNotFound());
	}

	@Test
	void delete_noContent() throws Exception {
		mockMvc.perform(delete("/api/comics/100")).andExpect(status().isNoContent());

		verify(comicService).delete(100L);
	}

	@Test
	void redraw_withAndWithoutModel_accepted() throws Exception {
		// given
		var redrawn = ComicDto.builder().id(101L).bookId(1L).sceneId(10L).status(ComicStatus.PENDING)
				.imageModel("gemini-3-pro-image").sourceComicId(100L).backgrounds(List.of())
				.costUsd(BigDecimal.ZERO).imageCostUsd(BigDecimal.ZERO).build();
		when(comicService.redraw(100L, "gemini-3-pro-image")).thenReturn(redrawn);
		when(comicService.redraw(100L, null)).thenReturn(redrawn);

		// when / then
		mockMvc.perform(post("/api/comics/100/redraw").contentType(MediaType.APPLICATION_JSON)
						.content("{\"imageModel\":\"gemini-3-pro-image\"}"))
				.andExpect(status().isAccepted())
				.andExpect(content().json(JSON.writeValueAsString(redrawn), JsonCompareMode.STRICT));
		mockMvc.perform(post("/api/comics/100/redraw")).andExpect(status().isAccepted());
	}

	@Test
	void redraw_unknownModel_badRequest() throws Exception {
		// given
		when(comicService.redraw(100L, "dall-e")).thenThrow(new InvalidRequestException("Image model dall-e is not "
																						 + "configured"));

		// when / then
		mockMvc.perform(post("/api/comics/100/redraw").contentType(MediaType.APPLICATION_JSON)
						.content("{\"imageModel\":\"dall-e\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.detail").value("Image model dall-e is not configured"));
	}

	@Test
	void redraw_modelTooLong_badRequest() throws Exception {
		mockMvc.perform(post("/api/comics/100/redraw").contentType(MediaType.APPLICATION_JSON)
						.content("{\"imageModel\":\"" + "x".repeat(101) + "\"}"))
				.andExpect(status().isBadRequest());

		verify(comicService, never()).redraw(anyLong(), any());
	}

	@Test
	void redraw_unfinishedOrUnknownComic_conflictOrNotFound() throws Exception {
		// given
		when(comicService.redraw(100L, null)).thenThrow(new ConflictException("Comic 100 is DRAWING_PANELS"));
		when(comicService.redraw(9L, null)).thenThrow(new ResourceNotFoundException("Comic 9 not found"));

		// when / then
		mockMvc.perform(post("/api/comics/100/redraw")).andExpect(status().isConflict());
		mockMvc.perform(post("/api/comics/9/redraw")).andExpect(status().isNotFound());
	}

	@Test
	void regeneratePanel_withAndWithoutBody_accepted() throws Exception {
		// given
		var image = ComicPanelImageDto.builder().id(501L).panelId(200L).version(2).status(ImageStatus.PENDING)
				.userPrompt("make it rain").costUsd(BigDecimal.ZERO).build();
		when(comicService.regeneratePanel(200L, "make it rain")).thenReturn(image);
		when(comicService.regeneratePanel(200L, null)).thenReturn(image);

		// when / then
		mockMvc.perform(post("/api/panels/200/images").contentType(MediaType.APPLICATION_JSON)
						.content("{\"prompt\":\"make it rain\"}"))
				.andExpect(status().isAccepted())
				.andExpect(content().json(JSON.writeValueAsString(image), JsonCompareMode.STRICT));
		mockMvc.perform(post("/api/panels/200/images")).andExpect(status().isAccepted());
	}

	@Test
	void regeneratePanel_promptTooLong_badRequest() throws Exception {
		mockMvc.perform(post("/api/panels/200/images").contentType(MediaType.APPLICATION_JSON)
						.content("{\"prompt\":\"" + "x".repeat(501) + "\"}"))
				.andExpect(status().isBadRequest());
	}

	@Test
	void saveBubbles_ok() throws Exception {
		// given
		var bubble = BubbleDto.builder().lineIndex(0).text("She is tolerable.").x(0.1).y(0.05).width(0.4).tailX(0.3)
				.tailY(0.6).seed(1.5).build();
		var saved = ComicPanelImageDto.builder().id(501L).panelId(200L).version(1).status(ImageStatus.READY)
				.costUsd(BigDecimal.ZERO).imageUrl("/api/panel-images/501").bubbles(List.of(bubble)).build();
		when(comicService.saveBubbles(501L, List.of(bubble))).thenReturn(saved);

		// when / then
		mockMvc.perform(put("/api/panel-images/501/bubbles").contentType(MediaType.APPLICATION_JSON)
						.content("{\"bubbles\":[{\"lineIndex\":0,\"text\":\"She is tolerable.\",\"x\":0.1,\"y\":0.05,"
								 + "\"width\":0.4,\"height\":null,\"tailX\":0.3,\"tailY\":0.6,\"seed\":1.5}]}"))
				.andExpect(status().isOk())
				.andExpect(content().json(JSON.writeValueAsString(saved), JsonCompareMode.STRICT));
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"{}",
			"{\"bubbles\":[null]}",
			"{\"bubbles\":[{\"lineIndex\":0,\"text\":\" \",\"x\":0.1,\"y\":0.1,\"width\":0.4,\"tailX\":0.3,\"tailY\":0.6,\"seed\":1}]}",
			"{\"bubbles\":[{\"lineIndex\":0,\"text\":\"a\",\"x\":1.2,\"y\":0.1,\"width\":0.4,\"tailX\":0.3,\"tailY\":0.6,\"seed\":1}]}",
			"{\"bubbles\":[{\"lineIndex\":0,\"text\":\"a\",\"x\":0.1,\"y\":-0.1,\"width\":0.4,\"tailX\":0.3,\"tailY\":0.6,\"seed\":1}]}",
			"{\"bubbles\":[{\"lineIndex\":0,\"text\":\"a\",\"x\":0.1,\"y\":0.1,\"width\":0,\"tailX\":0.3,\"tailY\":0.6,\"seed\":1}]}",
			"{\"bubbles\":[{\"lineIndex\":0,\"text\":\"a\",\"x\":0.1,\"y\":0.1,\"width\":0.4,\"height\":1.5,\"tailX\":0.3,\"tailY\":0.6,\"seed\":1}]}",
			"{\"bubbles\":[{\"lineIndex\":0,\"text\":\"a\",\"x\":0.1,\"y\":0.1,\"width\":0.4,\"tailY\":0.6,\"seed\":1}]}",
			"{\"bubbles\":[{\"lineIndex\":0,\"text\":\"a\",\"x\":0.1,\"y\":0.1,\"width\":0.4,\"tailX\":0.3,\"tailY\":0.6}]}"})
	void saveBubbles_invalidRequest_badRequest(String body) throws Exception {
		mockMvc.perform(put("/api/panel-images/501/bubbles").contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isBadRequest());

		verify(comicService, never()).saveBubbles(anyLong(), any());
	}

	@Test
	void saveBubbles_textTooLong_badRequest() throws Exception {
		mockMvc.perform(put("/api/panel-images/501/bubbles").contentType(MediaType.APPLICATION_JSON)
						.content("{\"bubbles\":[{\"lineIndex\":0,\"text\":\"" + "x".repeat(2001) + "\",\"x\":0.1,"
								 + "\"y\":0.1,\"width\":0.4,\"tailX\":0.3,\"tailY\":0.6,\"seed\":1}]}"))
				.andExpect(status().isBadRequest());
	}

	@Test
	void saveBubbles_serviceRejects_mapsToStatus() throws Exception {
		// given
		when(comicService.saveBubbles(501L, List.of())).thenThrow(new InvalidRequestException("one per line"));
		when(comicService.saveBubbles(502L, List.of())).thenThrow(new ConflictException("Panel image 502 is PENDING"));
		when(comicService.saveBubbles(9L, List.of())).thenThrow(new ResourceNotFoundException("not found"));

		// when / then
		mockMvc.perform(put("/api/panel-images/501/bubbles").contentType(MediaType.APPLICATION_JSON)
						.content("{\"bubbles\":[]}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.detail").value("one per line"));
		mockMvc.perform(put("/api/panel-images/502/bubbles").contentType(MediaType.APPLICATION_JSON)
				.content("{\"bubbles\":[]}")).andExpect(status().isConflict());
		mockMvc.perform(put("/api/panel-images/9/bubbles").contentType(MediaType.APPLICATION_JSON)
				.content("{\"bubbles\":[]}")).andExpect(status().isNotFound());
	}

	@Test
	void saveCaptions_ok() throws Exception {
		// given
		var caption = CaptionDto.builder().lineIndex(0).text("Tolerable.").build();
		var saved = ComicPanelImageDto.builder().id(501L).panelId(200L).version(1).status(ImageStatus.READY)
				.costUsd(BigDecimal.ZERO).imageUrl("/api/panel-images/501").captions(List.of(caption)).build();
		when(comicService.saveCaptions(501L, List.of(caption))).thenReturn(saved);

		// when / then
		mockMvc.perform(put("/api/panel-images/501/captions").contentType(MediaType.APPLICATION_JSON)
						.content("{\"captions\":[{\"lineIndex\":0,\"text\":\"Tolerable.\"}]}"))
				.andExpect(status().isOk())
				.andExpect(content().json(JSON.writeValueAsString(saved), JsonCompareMode.STRICT));
	}

	@ParameterizedTest
	@ValueSource(strings = {"{}", "{\"captions\":[null]}", "{\"captions\":[{\"lineIndex\":0,\"text\":\"\"}]}",
			"{\"captions\":[{\"lineIndex\":0}]}"})
	void saveCaptions_invalidRequest_badRequest(String body) throws Exception {
		mockMvc.perform(put("/api/panel-images/501/captions").contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isBadRequest());

		verify(comicService, never()).saveCaptions(anyLong(), any());
	}

	@Test
	void resetLettering_noContent() throws Exception {
		mockMvc.perform(delete("/api/panel-images/501/lettering")).andExpect(status().isNoContent());

		verify(comicService).resetLettering(501L);
	}

	@Test
	void resetLettering_unknownImage_notFound() throws Exception {
		// given
		doThrow(new ResourceNotFoundException("Panel image 9 not found")).when(comicService).resetLettering(9L);

		// when / then
		mockMvc.perform(delete("/api/panel-images/9/lettering")).andExpect(status().isNotFound());
	}

	@Test
	void getPanelImage_returnsBytesWithImmutableCache() throws Exception {
		// given
		var bytes = "png".getBytes(StandardCharsets.UTF_8);
		when(comicService.getPanelImage(501L)).thenReturn(new ComicImage(bytes, "image/png"));

		// when / then
		mockMvc.perform(get("/api/panel-images/501"))
				.andExpect(status().isOk())
				.andExpect(content().contentType("image/png"))
				.andExpect(header().string("Cache-Control", "max-age=31536000, public, immutable"))
				.andExpect(content().bytes(bytes));
	}

	@Test
	void getBackground_notReady_notFound() throws Exception {
		// given
		when(comicService.getBackground(100L)).thenThrow(new ResourceNotFoundException("no background"));

		// when / then
		mockMvc.perform(get("/api/comics/100/background")).andExpect(status().isNotFound());
	}

	@Test
	void getBackground_returnsBytes() throws Exception {
		// given
		var bytes = "bg".getBytes(StandardCharsets.UTF_8);
		when(comicService.getBackground(100L)).thenReturn(new ComicImage(bytes, "image/webp"));

		// when / then
		mockMvc.perform(get("/api/comics/100/background"))
				.andExpect(status().isOk())
				.andExpect(content().contentType("image/webp"))
				.andExpect(content().bytes(bytes));
	}

	@Test
	void getBackgroundImage_returnsCachedBytes() throws Exception {
		// given
		var bytes = "front".getBytes(StandardCharsets.UTF_8);
		when(comicService.getBackgroundImage(700L)).thenReturn(new ComicImage(bytes, "image/png"));

		// when / then
		mockMvc.perform(get("/api/comic-backgrounds/700"))
				.andExpect(status().isOk())
				.andExpect(content().contentType("image/png"))
				.andExpect(header().string("Cache-Control", "max-age=31536000, public, immutable"))
				.andExpect(content().bytes(bytes));
	}

	@Test
	void getBackgroundImage_notReady_notFound() throws Exception {
		// given
		when(comicService.getBackgroundImage(700L)).thenThrow(new ResourceNotFoundException("no image"));

		// when / then
		mockMvc.perform(get("/api/comic-backgrounds/700")).andExpect(status().isNotFound());
	}

	private static ComicDto comic() {
		return ComicDto.builder().id(100L).bookId(1L).sceneId(10L).status(ComicStatus.PENDING)
				.backgrounds(List.of()).costUsd(BigDecimal.ZERO).imageCostUsd(BigDecimal.ZERO).build();
	}

	@Configuration
	@EnableWebMvc
	static class TestConfig {
	}
}
