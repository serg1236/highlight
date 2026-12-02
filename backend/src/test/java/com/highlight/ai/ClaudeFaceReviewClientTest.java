package com.highlight.ai;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.highlight.ai.ClaudeStructuredCaller.CaptionedImage;
import com.highlight.config.AnthropicProperties;
import com.highlight.config.ComicProperties;
import com.highlight.config.ImageProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.List;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ClaudeFaceReviewClientTest {

	private static final String REVIEW_MODEL = "claude-sonnet-5-5";

	private static final AnthropicProperties.Pricing PRICING = new AnthropicProperties.Pricing(BigDecimal.ONE,
			BigDecimal.ONE, 100_000, BigDecimal.ONE, BigDecimal.ONE);

	private static final CaptionedImage REFERENCE = new CaptionedImage("Image 1: the reference head.",
			"reference".getBytes(StandardCharsets.UTF_8), "image/png");

	private static final CaptionedImage DRAWN = new CaptionedImage("Image 2: the panel's head.",
			"drawn".getBytes(StandardCharsets.UTF_8), "image/png");

	private WireMockServer server;

	private AnthropicClient anthropicClient;

	private ClaudeFaceReviewClient client;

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
		var comicProperties = new ComicProperties(REVIEW_MODEL, "medium", "medium", PRICING, 1500, 1, 4,
				new ComicProperties.Image("gemini-3.1-flash-image", List.of(new ComicProperties.ImageModel(
						"gemini-3.1-flash-image", new ImageProperties.Pricing(BigDecimal.ONE, BigDecimal.ONE)))),
				new ComicProperties.ScriptReview(false, REVIEW_MODEL, "low", PRICING, 2),
				new ComicProperties.Review(true, REVIEW_MODEL, "low", PRICING, 3, 80, BigDecimal.ZERO));
		client = new ClaudeFaceReviewClient(new ClaudeStructuredCaller(anthropicClient, properties), comicProperties);
	}

	@AfterEach
	void tearDown() {
		anthropicClient.close();
		server.stop();
	}

	@Test
	void review_sendsBothHeadsWithoutDescriptionAndParsesReview() {
		// given
		stubMessage("end_turn", "{\"differences\":[\"longer nose\"],\"verdict\":\"DRIFTED\"}");
		var expected = new ExtractionResponse<>(new FaceReview(List.of("longer nose"), FaceReview.Verdict.DRIFTED),
				new TokenUsage(3000, 200));

		// when
		var actual = client.review(REFERENCE, DRAWN);

		// then
		assertEquals(expected, actual);
		server.verify(postRequestedFor(urlPathEqualTo("/v1/messages"))
				.withRequestBody(matchingJsonPath("$.model", equalTo(REVIEW_MODEL)))
				.withRequestBody(matchingJsonPath("$.output_config.effort", equalTo("low")))
				.withRequestBody(containing("\"required\":[\"differences\",\"verdict\"]"))
				.withRequestBody(matchingJsonPath("$.messages[0].content[0].text",
						equalTo("Image 1: the reference head.")))
				.withRequestBody(matchingJsonPath("$.messages[0].content[1].source.data",
						equalTo(base64(REFERENCE.bytes()))))
				.withRequestBody(matchingJsonPath("$.messages[0].content[2].text",
						equalTo("Image 2: the panel's head.")))
				.withRequestBody(matchingJsonPath("$.messages[0].content[3].source.data",
						equalTo(base64(DRAWN.bytes()))))
				.withRequestBody(matchingJsonPath("$.messages[0].content[4].text", equalTo("Compare the two heads."))));
	}

	@Test
	void review_withoutVerdict_shouldThrowException() {
		// given
		stubMessage("end_turn", "{\"differences\":[],\"verdict\":null}");

		// when
		var exception = assertThrows(RuntimeException.class, () -> client.review(REFERENCE, DRAWN));

		// then
		assertEquals(ExtractionException.class, exception.getClass());
	}

	@Test
	void review_refused_shouldThrowException() {
		stubMessage("refusal", "{\"differences\":[],\"verdict\":\"SAME\"}");

		assertThrows(ExtractionException.class, () -> client.review(REFERENCE, DRAWN));
	}

	private void stubMessage(String stopReason, String outputJson) {
		var content = "[{\"type\":\"text\",\"text\":" + jsonString(outputJson) + "}]";
		server.stubFor(post(urlPathEqualTo("/v1/messages")).willReturn(aResponse()
				.withHeader("Content-Type", "application/json")
				.withBody("""
						{"id":"msg_test","type":"message","role":"assistant","model":"%s","content":%s,
						"stop_reason":"%s","stop_sequence":null,
						"usage":{"input_tokens":3000,"output_tokens":200}}""".formatted(REVIEW_MODEL, content,
						stopReason))));
	}

	private static String base64(byte[] bytes) {
		return Base64.getEncoder().encodeToString(bytes);
	}

	private static String jsonString(String value) {
		return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"";
	}
}
