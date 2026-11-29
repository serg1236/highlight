package com.highlight.ai;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.highlight.ai.PortraitDescriptionInput.SettingSummary;
import com.highlight.ai.PortraitDescriptionInput.Trait;
import com.highlight.config.AnthropicProperties;
import com.highlight.entity.CharacterSex;
import com.highlight.entity.ObservationCategory;
import com.highlight.entity.Realism;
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

class ClaudePortraitDescriptionClientTest {

	private static final String MODEL = "claude-haiku-5-5";

	private WireMockServer server;

	private AnthropicClient anthropicClient;

	private ClaudePortraitDescriptionClient client;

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
				new AnthropicProperties.Effort("medium", "low"), Duration.ofSeconds(30), 0,
				new AnthropicProperties.Pricing(BigDecimal.ONE, BigDecimal.ONE, 100_000, BigDecimal.ONE,
						BigDecimal.ONE));
		client = new ClaudePortraitDescriptionClient(new ClaudeStructuredCaller(anthropicClient, properties),
				properties);
	}

	@AfterEach
	void tearDown() {
		anthropicClient.close();
		server.stop();
	}

	@Test
	void describe_sendsTraitsWithLaterMarksAndSettingAndParsesDescription() {
		// given
		stubMessage("end_turn", """
				{"visualDescription":"young woman, dark curls, pale blue gown","inventedTraits":["pale blue gown"]}""");
		var input = new PortraitDescriptionInput(CharacterSex.FEMALE,
				List.of(new Trait(ObservationCategory.HAIR, "dark curls", false, false),
						new Trait(ObservationCategory.AGE, "about twenty", true, false),
						new Trait(ObservationCategory.MARKS, "bruised cheek", false, true)),
				List.of(),
				List.of(new Trait(ObservationCategory.SOCIAL_CLASS, "gentry", true, true)),
				new SettingSummary(Realism.REALISTIC, "c. 1811", null, "empire-waist gowns", "Regency England"));
		var expected = new ExtractionResponse<>(new PortraitDescription("young woman, dark curls, pale blue gown",
				List.of("pale blue gown")), new TokenUsage(300, 60));

		// when
		var actual = client.describe(input);

		// then
		assertEquals(expected, actual);
		server.verify(postRequestedFor(urlEqualTo("/v1/messages"))
				.withRequestBody(matchingJsonPath("$.output_config.effort", equalTo("low")))
				.withRequestBody(matchingJsonPath("$.system", containing("character reference image")))
				.withRequestBody(matchingJsonPath("$.system", containing("An observation marked (later)")))
				.withRequestBody(matchingJsonPath("$.system", containing("Unusual beings stay unusual")))
				.withRequestBody(matchingJsonPath("$.system",
						containing("A body part the observations call bare stays bare")))
				.withRequestBody(matchingJsonPath("$.messages[0].content", equalTo("Sex: FEMALE\n\n"
																				   + "Appearance:\n- [HAIR] dark curls\n- [AGE] about twenty (implied)\n"
																				   + "- [MARKS] bruised cheek (later)\n\n"
																				   + "Clothing:\n(none yet)\n\nRole:\n- [SOCIAL_CLASS] gentry (implied) (later)\n\n"
																				   + "Setting:\nrealism: REALISTIC\nperiod: c. 1811\nregion: unknown\n"
																				   + "clothing norms: empire-waist gowns\nsummary: Regency England"))));
	}

	@Test
	void describe_noSetting_saysUnknown() {
		// given
		stubMessage("end_turn", "{\"visualDescription\":\"a man\",\"inventedTraits\":[]}");
		var input = new PortraitDescriptionInput(CharacterSex.MALE, List.of(), List.of(), List.of(), null);

		// when
		client.describe(input);

		// then
		server.verify(postRequestedFor(urlEqualTo("/v1/messages"))
				.withRequestBody(matchingJsonPath("$.messages[0].content", containing("Setting:\nunknown"))));
	}

	@Test
	void describe_refusal_shouldThrowException() {
		stubMessage("refusal", "{\"visualDescription\":\"\",\"inventedTraits\":[]}");
		var input = new PortraitDescriptionInput(CharacterSex.MALE, List.of(), List.of(), List.of(), null);

		assertThrows(ExtractionException.class, () -> client.describe(input));
	}

	@ParameterizedTest
	@ValueSource(strings = {"{\"visualDescription\":\"\",\"inventedTraits\":[]}",
			"{\"visualDescription\":\"  \",\"inventedTraits\":[\"grey hair\"]}",
			"{\"inventedTraits\":[]}"})
	void describe_blankDescription_shouldThrowException(String outputJson) {
		stubMessage("end_turn", outputJson);
		var input = new PortraitDescriptionInput(CharacterSex.MALE, List.of(), List.of(), List.of(), null);

		var exception = assertThrows(ExtractionException.class, () -> client.describe(input));

		assertEquals("Model returned an empty visualDescription", exception.getMessage());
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
