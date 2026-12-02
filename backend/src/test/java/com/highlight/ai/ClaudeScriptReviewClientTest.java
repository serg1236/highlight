package com.highlight.ai;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.highlight.config.AnthropicProperties;
import com.highlight.config.ComicProperties;
import com.highlight.config.ImageProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ClaudeScriptReviewClientTest {

	private static final String REVIEW_MODEL = "claude-opus-5-5";

	private static final AnthropicProperties.Pricing PRICING = new AnthropicProperties.Pricing(BigDecimal.ONE,
			BigDecimal.ONE, 100_000, BigDecimal.ONE, BigDecimal.ONE);

	private WireMockServer server;

	private AnthropicClient anthropicClient;

	private ClaudeScriptReviewClient client;

	@BeforeEach
	void setUp() {
		server = new WireMockServer(options().dynamicPort());
		server.start();
		anthropicClient = AnthropicOkHttpClient.builder()
				.apiKey("test-key")
				.baseUrl(server.baseUrl())
				.maxRetries(0)
				.build();
		var properties = new AnthropicProperties("test-key", server.baseUrl(), "claude-haiku-5-5", 32000,
				new AnthropicProperties.Effort("medium", "low"), Duration.ofSeconds(30), 0, PRICING);
		var comicProperties = new ComicProperties("claude-sonnet-5-5", "high", "medium", PRICING, 1500, 1, 4,
				new ComicProperties.Image("gemini-3.1-flash-image", List.of(new ComicProperties.ImageModel(
						"gemini-3.1-flash-image", new ImageProperties.Pricing(BigDecimal.ONE, BigDecimal.ONE)))),
				new ComicProperties.ScriptReview(true, REVIEW_MODEL, "low", PRICING, 2),
				new ComicProperties.Review(false, "claude-sonnet-5-5", "medium", PRICING, 3, 80, BigDecimal.ZERO));
		client = new ClaudeScriptReviewClient(new ClaudeStructuredCaller(anthropicClient, properties), comicProperties);
	}

	@AfterEach
	void tearDown() {
		anthropicClient.close();
		server.stop();
	}

	@Test
	void review_parsesIssues() {
		// given
		stubMessage("end_turn", """
				{"issues":[{"panel":2,"severity":"BREAK","problem":"The question has no answer.",\
				"fix":"Add: From the case."}]}""");
		var expected = new ExtractionResponse<>(new ScriptReview(List.of(new ScriptReview.Issue(2,
				ScriptReview.Severity.BREAK, "The question has no answer.", "Add: From the case."))),
				new TokenUsage(900, 400));

		// when
		var actual = client.review(new ScriptReviewInput("the office", 6, "Panel 1", "The scene."));

		// then
		assertEquals(expected, actual);
	}

	@Test
	void review_sendsComicAndSceneToTheReviewModelWithFallback() {
		// given
		stubMessage("end_turn", "{\"issues\":[]}");

		// when
		client.review(new ScriptReviewInput("the office", 6, "Panel 1", "The scene."));

		// then
		server.verify(postRequestedFor(urlPathEqualTo("/v1/messages"))
				.withHeader("anthropic-beta", containing("server-side-fallback-2026-07-01"))
				.withRequestBody(matchingJsonPath("$.model", equalTo(REVIEW_MODEL)))
				.withRequestBody(matchingJsonPath("$.output_config.effort", equalTo("low")))
				.withRequestBody(matchingJsonPath("$.system", containing("reads as a conversation")))
				.withRequestBody(matchingJsonPath("$.messages[0].content", equalTo("""
						Request: the office
						Panels: 6

						<comic>
						Panel 1
						</comic>
						<scene>
						The scene.
						</scene>"""))));
	}

	@ParameterizedTest
	@ValueSource(strings = {"", " "})
	void review_noRequestOrPanelCount_sendsDefaults(String request) {
		// given
		stubMessage("end_turn", "{\"issues\":[]}");

		// when
		client.review(new ScriptReviewInput(request, null, "Panel 1", "The scene."));

		// then
		server.verify(postRequestedFor(urlPathEqualTo("/v1/messages"))
				.withRequestBody(matchingJsonPath("$.messages[0].content",
						containing("Request: none\nPanels: chosen by the script, 2-10\n"))));
	}

	@Test
	void review_withoutIssues_shouldThrowException() {
		// given
		stubMessage("end_turn", "{\"issues\":null}");
		var input = new ScriptReviewInput(null, null, "Panel 1", "The scene.");

		// when
		var exception = assertThrows(ExtractionException.class, () -> client.review(input));

		// then
		assertEquals("Model returned a script review without issues", exception.getMessage());
	}

	private void stubMessage(String stopReason, String outputJson) {
		var content = "[{\"type\":\"text\",\"text\":" + jsonString(outputJson) + "}]";
		server.stubFor(post(urlPathEqualTo("/v1/messages")).willReturn(aResponse()
				.withHeader("Content-Type", "application/json")
				.withBody("""
						{"id":"msg_test","type":"message","role":"assistant","model":"%s","content":%s,
						"stop_reason":"%s","stop_sequence":null,
						"usage":{"input_tokens":900,"output_tokens":400}}""".formatted(REVIEW_MODEL, content,
						stopReason))));
	}

	private static String jsonString(String value) {
		return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"";
	}
}
