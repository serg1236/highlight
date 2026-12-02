package com.highlight.voice.ai;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.highlight.ai.ClaudeStructuredCaller;
import com.highlight.ai.ExtractionResponse;
import com.highlight.ai.PortraitDescriptionInput.SettingSummary;
import com.highlight.ai.TokenUsage;
import com.highlight.config.AnthropicProperties;
import com.highlight.entity.CharacterSex;
import com.highlight.entity.Realism;
import com.highlight.voice.config.VoiceProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ClaudeVoiceCastingClientTest {

	private static final String CASTING_MODEL = "claude-sonnet-5-5";

	private static final AnthropicProperties.Pricing PRICING = new AnthropicProperties.Pricing(BigDecimal.ONE,
			BigDecimal.ONE, 100_000, BigDecimal.ONE, BigDecimal.ONE);

	private static final CastingSubject TARAS = new CastingSubject(5L, "Taras Bulba", List.of("the colonel"),
			CharacterSex.MALE, List.of("grey moustache", "old"), List.of("Cossack colonel"),
			List.of("Turn around, son!"), "deeper, gravelly");

	private static final VoiceCastingInput INPUT = new VoiceCastingInput("uk",
			new SettingSummary(Realism.REALISTIC, "17th century", "Ukraine", "sharovary", "steppe"), List.of(TARAS));

	private WireMockServer server;

	private AnthropicClient anthropicClient;

	private ClaudeVoiceCastingClient client;

	@BeforeEach
	void setUp() {
		server = new WireMockServer(options().dynamicPort());
		server.start();
		anthropicClient = AnthropicOkHttpClient.builder()
				.apiKey("test-key")
				.baseUrl(server.baseUrl())
				.maxRetries(0)
				.build();
		var anthropicProperties = new AnthropicProperties("test-key", server.baseUrl(), "claude-haiku-5-5", 32000,
				new AnthropicProperties.Effort("medium", "low"), Duration.ofSeconds(30), 0, PRICING);
		var voiceProperties = new VoiceProperties("key", "http://localhost", "eleven_v4", "mp3_44100_128",
				Duration.ofSeconds(10), 1, new VoiceProperties.Pricing(BigDecimal.ONE), "narrator",
				new VoiceProperties.Voices(List.of(new VoiceProperties.Voice("m", "M")),
						List.of(new VoiceProperties.Voice("f", "F")), List.of(new VoiceProperties.Voice("n", "N"))),
				new VoiceProperties.Casting(true, CASTING_MODEL, "medium", 20, 10, 25), "Hi! My name is %s.");
		client = new ClaudeVoiceCastingClient(new ClaudeStructuredCaller(anthropicClient, anthropicProperties),
				voiceProperties);
	}

	@AfterEach
	void tearDown() {
		anthropicClient.close();
		server.stop();
	}

	@Test
	void planSearches_parsesPlan() {
		// given
		stubMessage("""
				{"characters":[{"characterId":5,"searches":[{"search":"gravelly old warrior","gender":"male",\
				"age":"old","accent":""}]}]}""");
		var expected = new ExtractionResponse<>(new VoiceSearchPlan(List.of(new VoiceSearchPlan.CharacterSearches(5L,
				List.of(new VoiceSearchPlan.Search("gravelly old warrior", "male", "old", ""))))),
				new TokenUsage(500, 100));

		// when
		var actual = client.planSearches(INPUT);

		// then
		assertEquals(expected, actual);
	}

	@Test
	void planSearches_sendsCharacterAndContextOnCastingModel() {
		// given
		stubMessage("{\"characters\":[]}");

		// when
		client.planSearches(INPUT);

		// then
		server.verify(postRequestedFor(urlPathEqualTo("/v1/messages"))
				.withRequestBody(matchingJsonPath("$.model", equalTo(CASTING_MODEL)))
				.withRequestBody(matchingJsonPath("$.output_config.effort", equalTo("medium")))
				.withRequestBody(matchingJsonPath("$.system", containing("Never filter by the book's language")))
				.withRequestBody(matchingJsonPath("$.messages[0].content", containing("Book language: uk")))
				.withRequestBody(matchingJsonPath("$.messages[0].content",
						containing("realism REALISTIC; period 17th century; region Ukraine")))
				.withRequestBody(matchingJsonPath("$.messages[0].content", containing("""
						## Character id 5
						Name: Taras Bulba
						Also called: the colonel
						Sex: MALE
						Appearance:
						- grey moustache
						- old
						Role:
						- Cossack colonel
						Lines they say:
						- Turn around, son!
						User's wish for the voice: deeper, gravelly""")))
				.withRequestBody(notContaining("sharovary")));
	}

	@Test
	void choose_sendsCandidatesAndParsesChoices() {
		// given
		stubMessage("""
				{"choices":[{"characterId":5,"voiceId":"lib-1","reason":"Old and gravelly.",\
				"greeting":"Привіт! Мене звати Тарас Бульба."}]}""");
		var candidates = Map.of(5L, List.of(new LibraryVoice("lib-1", "owner-1", "Pete", "An  old\nsea dog.",
				"male", "old", "british", "en", "gruff", null, false)));
		var expected = new ExtractionResponse<>(new VoiceChoices(List.of(new VoiceChoices.Choice(5L, "lib-1",
				"Old and gravelly.", "Привіт! Мене звати Тарас Бульба."))), new TokenUsage(500, 100));

		// when
		var actual = client.choose(INPUT, candidates);

		// then
		assertEquals(expected, actual);
		server.verify(postRequestedFor(urlPathEqualTo("/v1/messages"))
				.withRequestBody(matchingJsonPath("$.system", containing("a candidate's own language is only a "
																		 + "tie-breaker")))
				.withRequestBody(matchingJsonPath("$.messages[0].content", containing(
						"Candidates:\n- voice_id lib-1 | Pete | male, old, british, language en, gruff | An old sea "
						+ "dog."))));
	}

	@Test
	void choose_noCandidatesForCharacter_saysNone() {
		// given
		stubMessage("{\"choices\":[]}");

		// when
		client.choose(INPUT, Map.of());

		// then
		server.verify(postRequestedFor(urlPathEqualTo("/v1/messages"))
				.withRequestBody(matchingJsonPath("$.messages[0].content", containing("Candidates:\n(none)"))));
	}

	private void stubMessage(String outputJson) {
		var content = "[{\"type\":\"text\",\"text\":" + jsonString(outputJson) + "}]";
		server.stubFor(post(urlPathEqualTo("/v1/messages")).willReturn(aResponse()
				.withHeader("Content-Type", "application/json")
				.withBody("""
						{"id":"msg_test","type":"message","role":"assistant","model":"%s","content":%s,
						"stop_reason":"end_turn","stop_sequence":null,
						"usage":{"input_tokens":500,"output_tokens":100}}""".formatted(CASTING_MODEL, content))));
	}

	private static String jsonString(String value) {
		return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"";
	}
}
