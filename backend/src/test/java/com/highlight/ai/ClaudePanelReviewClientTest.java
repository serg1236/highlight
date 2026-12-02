package com.highlight.ai;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.highlight.ai.ClaudeStructuredCaller.CaptionedImage;
import com.highlight.ai.PanelReviewInput.ChecklistItem;
import com.highlight.config.AnthropicProperties;
import com.highlight.config.ComicProperties;
import com.highlight.config.ImageProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClaudePanelReviewClientTest {

	private static final String REVIEW_MODEL = "claude-sonnet-5-5";

	private static final AnthropicProperties.Pricing PRICING = new AnthropicProperties.Pricing(BigDecimal.ONE,
			BigDecimal.ONE, 100_000, BigDecimal.ONE, BigDecimal.ONE);

	private static final byte[] PANEL = "panel".getBytes(StandardCharsets.UTF_8);

	private static final byte[] BACKGROUND = "background".getBytes(StandardCharsets.UTF_8);

	private static final String REVIEW = """
			{"checks":[{"id":"people","comparison":"one man","pass":true,"severity":"MINOR","note":""},
			{"id":"person-A-outfit","comparison":"nightshirt; long coat","pass":false,"severity":"CRITICAL",
			"note":"wears a long coat"}],
			"heads":[{"person":"A","image":1,"left":10,"top":20,"right":110,"bottom":170}],
			"repair":"Replace the man's long coat with a white nightshirt"}""";

	private WireMockServer server;

	private AnthropicClient anthropicClient;

	private ClaudePanelReviewClient client;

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
		client = new ClaudePanelReviewClient(new ClaudeStructuredCaller(anthropicClient, properties), comicProperties);
	}

	@AfterEach
	void tearDown() {
		anthropicClient.close();
		server.stop();
	}

	@Test
	void review_sendsCaptionedImagesAndChecklistAndParsesReview() {
		// given
		stubMessage("end_turn", REVIEW);
		var expected = new ExtractionResponse<>(new PanelReview(List.of(
				new PanelReview.Check("people", "one man", true, PanelReview.Severity.MINOR, ""),
				new PanelReview.Check("person-A-outfit", "nightshirt; long coat", false,
						PanelReview.Severity.CRITICAL, "wears a long coat")),
				List.of(new PanelReview.Head("A", 1, 10, 20, 110, 170)),
				"Replace the man's long coat with a white nightshirt"), new TokenUsage(3000, 200));

		// when
		var actual = client.review(input());

		// then
		assertEquals(expected, actual);
		server.verify(postRequestedFor(urlPathEqualTo("/v1/messages"))
				.withHeader("anthropic-beta", containing("server-side-fallback-2026-07-01"))
				.withRequestBody(matchingJsonPath("$.model", equalTo(REVIEW_MODEL)))
				.withRequestBody(matchingJsonPath("$.output_config.effort", equalTo("low")))
				.withRequestBody(matchingJsonPath("$.system", containing("Image 1 is the panel")))
				.withRequestBody(matchingJsonPath("$.system", containing("the image decides")))
				.withRequestBody(containing("\"required\":[\"comparison\",\"id\",\"note\",\"pass\",\"severity\"]"))
				.withRequestBody(not(matchingJsonPath("$.output_config.format.schema.properties.score")))
				.withRequestBody(matchingJsonPath("$.messages[0].content[0].text",
						equalTo("Image 1: the panel to review.")))
				.withRequestBody(matchingJsonPath("$.messages[0].content[1].source.media_type",
						equalTo("image/jpeg")))
				.withRequestBody(matchingJsonPath("$.messages[0].content[1].source.data", equalTo(base64(PANEL))))
				.withRequestBody(matchingJsonPath("$.messages[0].content[2].text",
						equalTo("Image 2: the empty location of the scene, facing its back wall.")))
				.withRequestBody(matchingJsonPath("$.messages[0].content[3].source.data",
						equalTo(base64(BACKGROUND))))
				.withRequestBody(matchingJsonPath("$.messages[0].content[4].text", equalTo("""
						Checklist:
						- people: Exactly these people, each once: person A.
						- person-A-outfit: Person A wears a white nightshirt."""))));
		assertTrue(actual.result().hasCriticalFailure());
	}

	@Test
	void review_decodableImages_sendsTheirPixelSizes() throws IOException {
		// given
		stubMessage("end_turn", REVIEW);
		var bytes = new ByteArrayOutputStream();
		ImageIO.write(new BufferedImage(1024, 768, BufferedImage.TYPE_INT_RGB), "png", bytes);
		var input = input();

		// when
		client.review(new PanelReviewInput(new CaptionedImage("Image 1: the panel to review.", bytes.toByteArray(),
				"image/png"), input.references(), input.checklist()));

		// then
		server.verify(postRequestedFor(urlPathEqualTo("/v1/messages"))
				.withRequestBody(matchingJsonPath("$.messages[0].content[0].text",
						equalTo("Image 1: the panel to review. 1024 x 768 pixels."))));
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = {
			"'' | Model returned a panel review without checks",
			"people | Model returned a panel review of [people] instead of [people, person-A-outfit]",
			"people,people | Model returned a panel review of [people, people] instead of [people, person-A-outfit]",
			"people,person-A-outfit,hat | Model returned a panel review of [hat, people, person-A-outfit] instead of "
			+ "[people, person-A-outfit]"
	})
	void review_notEveryItemAnsweredOnce_shouldThrowException(String ids, String message) {
		// given
		var checks = Stream.of(ids.split(",")).filter(id -> !id.isEmpty())
				.map(id -> "{\"id\":\"" + id + "\",\"comparison\":\"\",\"pass\":true,\"severity\":\"MINOR\",\"note\":\"\"}")
				.collect(Collectors.joining(","));
		stubMessage("end_turn", "{\"checks\":[" + checks + "],\"heads\":[],\"repair\":\"\"}");

		// when
		var exception = assertThrows(ExtractionException.class, () -> client.review(input()));

		// then
		assertEquals(message, exception.getMessage());
	}

	@Test
	void review_refused_shouldThrowException() {
		stubMessage("refusal", REVIEW);

		assertThrows(ExtractionException.class, () -> client.review(input()));
	}

	private static PanelReviewInput input() {
		return new PanelReviewInput(new CaptionedImage("Image 1: the panel to review.", PANEL, "image/jpeg"),
				List.of(new CaptionedImage("Image 2: the empty location of the scene, facing its back wall.",
						BACKGROUND, "image/png")),
				List.of(new ChecklistItem("people", "Exactly these people, each once: person A."),
						new ChecklistItem("person-A-outfit", "Person A wears a white nightshirt.")));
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
