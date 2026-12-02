package com.highlight.ai;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.highlight.config.AnthropicProperties;
import com.highlight.config.ComicProperties;
import com.highlight.config.ImageProperties;
import com.highlight.entity.TimeOfDay;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ClaudeSceneSelectionClientTest {

	private static final String MODEL = "claude-haiku-5-5";

	private static final ComicProperties.Image IMAGE = new ComicProperties.Image("gemini-3.1-flash-image",
			List.of(new ComicProperties.ImageModel("gemini-3.1-flash-image", new ImageProperties.Pricing(
					BigDecimal.ONE, BigDecimal.ONE))));

	private static final AnthropicProperties.Pricing PRICING = new AnthropicProperties.Pricing(BigDecimal.ONE,
			BigDecimal.ONE, 100_000, BigDecimal.ONE, BigDecimal.ONE);

	private static final ComicProperties.ScriptReview SCRIPT_REVIEW = new ComicProperties.ScriptReview(false, "claude-sonnet-5-5", "low",
			PRICING, 2);

	private static final ComicProperties.Review REVIEW = new ComicProperties.Review(false, "claude-sonnet-5-5", "low",
			PRICING, 3, 80, BigDecimal.ZERO);

	private WireMockServer server;

	private AnthropicClient anthropicClient;

	private ClaudeSceneSelectionClient client;

	@BeforeEach
	void setUp() {
		server = new WireMockServer(options().dynamicPort());
		server.start();
		anthropicClient = AnthropicOkHttpClient.builder()
				.apiKey("test-key")
				.baseUrl(server.baseUrl())
				.maxRetries(0)
				.build();
		var properties = new AnthropicProperties("test-key", server.baseUrl(), MODEL, 32000,
				new AnthropicProperties.Effort("medium", "low"), Duration.ofSeconds(30), 0, PRICING);
		var comicProperties = new ComicProperties("claude-sonnet-5-5", "medium", "high", PRICING, 1500, 1, 4, IMAGE, SCRIPT_REVIEW,
				REVIEW);
		client = new ClaudeSceneSelectionClient(new ClaudeStructuredCaller(anthropicClient, properties),
				comicProperties);
	}

	@AfterEach
	void tearDown() {
		anthropicClient.close();
		server.stop();
	}

	@Test
	void select_sendsNumberedScenesWithSpeakersAndParsesSelection() {
		// given
		stubMessage("end_turn", """
				{"matched":true,"sceneIndex":3,"reason":"They first meet at the ball.",
				"alternatives":[{"sceneIndex":7,"reason":"They talk again later."}]}""");
		var scenes = List.of(
				new SceneOption(30L, 3, "Assembly rooms", TimeOfDay.EVENING, List.of("Elizabeth", "Darcy", "Bingley"),
						List.of("Darcy", "Bingley"), "A ball where Darcy refuses to dance."),
				new SceneOption(70L, 7, null, TimeOfDay.UNKNOWN, List.of(), List.of(), "A letter arrives."));
		var expected = new ExtractionResponse<>(new SceneSelection(true, 3, "They first meet at the ball.",
				List.of(new SceneSelection.Alternative(7, "They talk again later."))), new TokenUsage(300, 60));

		// when
		var actual = client.select("first meeting of Elizabeth and Darcy", scenes);

		// then
		assertEquals(expected, actual);
		server.verify(postRequestedFor(urlEqualTo("/v1/messages"))
				.withRequestBody(matchingJsonPath("$.model", equalTo(MODEL)))
				.withRequestBody(matchingJsonPath("$.output_config.effort", equalTo("high")))
				.withRequestBody(matchingJsonPath("$.output_config.format.type", equalTo("json_schema")))
				.withRequestBody(matchingJsonPath("$.system", containing("Use the reading order")))
				.withRequestBody(matchingJsonPath("$.messages[0].content", equalTo(
						"Request: first meeting of Elizabeth and Darcy\n\nScenes:\n"
						+ "#3 | Assembly rooms | EVENING | Elizabeth, Darcy*, Bingley* | A ball where Darcy refuses to "
						+ "dance.\n"
						+ "#7 | unknown place | UNKNOWN | nobody named | A letter arrives."))));
	}

	@Test
	void select_refusal_shouldThrowException() {
		stubMessage("refusal", "{\"matched\":false,\"sceneIndex\":0,\"reason\":\"\",\"alternatives\":[]}");

		assertThrows(ExtractionException.class, () -> client.select("anything", List.of()));
	}

	private void stubMessage(String stopReason, String outputJson) {
		var content = "[{\"type\":\"text\",\"text\":" + jsonString(outputJson) + "}]";
		server.stubFor(post(urlEqualTo("/v1/messages")).willReturn(aResponse()
				.withHeader("Content-Type", "application/json")
				.withBody("""
						{"id":"msg_test","type":"message","role":"assistant","model":"%s","content":%s,
						"stop_reason":"%s","stop_sequence":null,
						"usage":{"input_tokens":300,"output_tokens":60}}""".formatted(MODEL, content, stopReason))));
	}

	private static String jsonString(String value) {
		return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"";
	}
}
