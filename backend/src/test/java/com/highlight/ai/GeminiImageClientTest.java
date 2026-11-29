package com.highlight.ai;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.google.genai.Client;
import com.google.genai.types.HttpOptions;
import com.google.genai.types.HttpRetryOptions;
import com.highlight.ai.ImageGenerationClient.SourceImage;
import com.highlight.config.ImageProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.List;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.junit.jupiter.api.Assertions.*;

class GeminiImageClientTest {

	private static final String MODEL = "gemini-3.1-flash-image";

	private static final String ENDPOINT = "/v1beta/models/" + MODEL + ":generateContent";

	private static final byte[] IMAGE = "png-bytes".getBytes(StandardCharsets.UTF_8);

	private WireMockServer server;

	private Client geminiClient;

	private GeminiImageClient client;

	@BeforeEach
	void setUp() {
		server = new WireMockServer(options().dynamicPort());
		server.start();
		geminiClient = Client.builder()
				.apiKey("test-key")
				.httpOptions(HttpOptions.builder()
						.baseUrl(server.baseUrl())
						.retryOptions(HttpRetryOptions.builder().attempts(1))
						.build())
				.build();
		var properties = new ImageProperties("test-key", server.baseUrl(), MODEL, "3:4", Duration.ofSeconds(30), 1,
				new ImageProperties.Pricing(BigDecimal.ONE, BigDecimal.ONE));
		client = new GeminiImageClient(geminiClient, properties);
	}

	@AfterEach
	void tearDown() {
		geminiClient.close();
		server.stop();
	}

	@Test
	void generate_returnsInlineImageAndUsage() {
		// given
		stubResponse("""
				{"candidates":[{"content":{"role":"model","parts":[{"text":"Here it is."},
				{"inlineData":{"mimeType":"image/png","data":"%s"}}]},"finishReason":"STOP"}],
				"usageMetadata":{"promptTokenCount":120,"candidatesTokenCount":1290,"thoughtsTokenCount":30}}"""
				.formatted(base64(IMAGE)));

		// when
		var actual = client.generate("draw a person");

		// then
		assertArrayEquals(IMAGE, actual.bytes());
		assertEquals(new GeneratedImage(actual.bytes(), "image/png", 120, 1320), actual);
		server.verify(postRequestedFor(urlPathEqualTo(ENDPOINT))
				.withHeader("x-goog-api-key", equalTo("test-key"))
				.withRequestBody(matchingJsonPath("$.contents[0].parts[0].text", equalTo("draw a person")))
				.withRequestBody(matchingJsonPath("$.generationConfig.responseModalities[1]", equalTo("IMAGE")))
				.withRequestBody(matchingJsonPath("$.generationConfig.imageConfig.aspectRatio", equalTo("3:4"))));
	}

	@Test
	void edit_sendsSourceImageBeforePrompt() {
		// given
		stubResponse("""
				{"candidates":[{"content":{"role":"model","parts":[
				{"inlineData":{"mimeType":"image/webp","data":"%s"}}]},"finishReason":"STOP"}]}"""
				.formatted(base64(IMAGE)));
		var source = "source".getBytes(StandardCharsets.UTF_8);

		// when
		var actual = client.edit("add a hat", new SourceImage(source, "image/png"));

		// then
		assertEquals(new GeneratedImage(actual.bytes(), "image/webp", 0, 0), actual);
		server.verify(postRequestedFor(urlPathEqualTo(ENDPOINT))
				.withRequestBody(matchingJsonPath("$.contents[0].parts[0].inlineData.mimeType", equalTo("image/png")))
				.withRequestBody(matchingJsonPath("$.contents[0].parts[0].inlineData.data", equalTo(base64(source))))
				.withRequestBody(matchingJsonPath("$.contents[0].parts[1].text", equalTo("add a hat"))));
	}

	@Test
	void generate_withReferences_sendsImagesInOrderThenPromptWithAspectRatio() {
		// given
		stubResponse("""
				{"candidates":[{"content":{"role":"model","parts":[
				{"inlineData":{"mimeType":"image/png","data":"%s"}}]},"finishReason":"STOP"}],
				"usageMetadata":{"promptTokenCount":2300,"candidatesTokenCount":1290}}"""
				.formatted(base64(IMAGE)));
		var background = "background".getBytes(StandardCharsets.UTF_8);
		var portrait = "portrait".getBytes(StandardCharsets.UTF_8);

		// when
		var actual = client.generate("draw panel", List.of(new SourceImage(background, "image/png"),
				new SourceImage(portrait, "image/webp")), "16:9");

		// then
		assertEquals(new GeneratedImage(actual.bytes(), "image/png", 2300, 1290), actual);
		server.verify(postRequestedFor(urlPathEqualTo(ENDPOINT))
				.withRequestBody(matchingJsonPath("$.contents[0].parts[0].inlineData.data", equalTo(base64(background))))
				.withRequestBody(matchingJsonPath("$.contents[0].parts[1].inlineData.mimeType", equalTo("image/webp")))
				.withRequestBody(matchingJsonPath("$.contents[0].parts[1].inlineData.data", equalTo(base64(portrait))))
				.withRequestBody(matchingJsonPath("$.contents[0].parts[2].text", equalTo("draw panel")))
				.withRequestBody(matchingJsonPath("$.generationConfig.imageConfig.aspectRatio", equalTo("16:9"))));
	}

	@Test
	void generateWith_otherModel_callsThatModel() {
		// given
		var endpoint = "/v1beta/models/gemini-3-pro-image:generateContent";
		server.stubFor(post(urlPathEqualTo(endpoint)).willReturn(aResponse()
				.withHeader("Content-Type", "application/json")
				.withBody("""
						{"candidates":[{"content":{"role":"model","parts":[
						{"inlineData":{"mimeType":"image/png","data":"%s"}}]},"finishReason":"STOP"}]}"""
						.formatted(base64(IMAGE)))));

		// when
		var actual = client.generateWith("gemini-3-pro-image", "draw panel", List.of(), "1:1");

		// then
		assertEquals(new GeneratedImage(actual.bytes(), "image/png", 0, 0), actual);
		server.verify(postRequestedFor(urlPathEqualTo(endpoint))
				.withRequestBody(matchingJsonPath("$.generationConfig.imageConfig.aspectRatio", equalTo("1:1"))));
		server.verify(0, postRequestedFor(urlPathEqualTo(ENDPOINT)));
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = {
			"{\"candidates\":[{\"content\":{\"parts\":[]},\"finishReason\":\"IMAGE_SAFETY\"}]}"
			+ " | Model stopped with IMAGE_SAFETY",
			"{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"I cannot draw that.\"}]},\"finishReason\":\"STOP\"}]}"
			+ " | Model returned no image: I cannot draw that.",
			"{\"promptFeedback\":{\"blockReason\":\"SAFETY\"}} | Prompt blocked: SAFETY",
			"{\"candidates\":[]} | Model returned no candidate"
	})
	void generate_noImage_shouldThrowException(String body, String message) {
		// given
		stubResponse(body);

		// when
		var exception = assertThrows(ImageGenerationException.class, () -> client.generate("draw"));

		// then
		assertEquals(message, exception.getMessage());
	}

	@Test
	void model_returnsConfiguredModel() {
		assertEquals(MODEL, client.model());
	}

	private void stubResponse(String body) {
		server.stubFor(post(urlPathEqualTo(ENDPOINT)).willReturn(aResponse()
				.withHeader("Content-Type", "application/json")
				.withBody(body)));
	}

	private static String base64(byte[] bytes) {
		return Base64.getEncoder().encodeToString(bytes);
	}
}
