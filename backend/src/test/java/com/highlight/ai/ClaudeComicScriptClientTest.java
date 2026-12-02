package com.highlight.ai;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.highlight.ai.ComicScriptInput.CastMember;
import com.highlight.config.AnthropicProperties;
import com.highlight.config.ComicProperties;
import com.highlight.config.ImageProperties;
import com.highlight.entity.CameraFacing;
import com.highlight.entity.CharacterSex;
import com.highlight.entity.PanelAspect;
import com.highlight.entity.PanelShot;
import com.highlight.entity.TimeOfDay;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.stream.Stream;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ClaudeComicScriptClientTest {

	private static final String SCRIPT_MODEL = "claude-sonnet-5-5";

	private static final String PANEL = """
			{"shot":"%s","aspect":"WIDE","location":%s,"characters":[{"name":"Darcy","pose":"stands stiffly",\
			"looks":""}],"composition":"[A] by the window","extras":"","dialog":[{"speaker":"Darcy",\
			"quote":"She is tolerable.","delivery":"coldly"}],"sourceQuote":"He looked at her.","cameraFacing":"BACK",\
			"narration":"He looked at her."}""";

	private static final String LOCATIONS = """
			"locations":[{"name":"ballroom","description":"an empty ballroom","roomLayout":["window: left wall"]}]""";

	private static final String CONTINUITY = """
			"cast":[{"name":"Darcy","outfit":"a white nightshirt","features":"",\
			"props":"a candle","differsFromReference":true,"bodyDiffers":false}]""";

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

	private ClaudeComicScriptClient client;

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
		var comicProperties = new ComicProperties(SCRIPT_MODEL, "medium", "medium", PRICING, 1500, 1, 4, IMAGE, SCRIPT_REVIEW,
				REVIEW);
		client = new ClaudeComicScriptClient(new ClaudeStructuredCaller(anthropicClient, properties), comicProperties,
				JsonMapper.builder().build());
	}

	@AfterEach
	void tearDown() {
		anthropicClient.close();
		server.stop();
	}

	@Test
	void write_callsScriptModelWithFallbackAndParsesScript() {
		// given
		stubMessage("end_turn", script(2));
		var figure = new ComicScript.Figure("Darcy", "stands stiffly", "");
		var line = new ComicScript.Line("Darcy", "She is tolerable.", "coldly");
		var panel = new ComicScript.Panel(PanelShot.ESTABLISHING, PanelAspect.WIDE, 0, List.of(figure),
				"[A] by the window", "", List.of(line), "He looked at her.", CameraFacing.BACK, "He looked at her.");
		var look = new ComicScript.CastLook("Darcy", "a white nightshirt", "", "a candle", true, false);
		var location = new ComicScript.Location("ballroom", "an empty ballroom", List.of("window: left wall"));
		var expected = new ExtractionResponse<>(new ComicScript(List.of(location), List.of(panel, panel),
				List.of(look)), new TokenUsage(900, 400));

		// when
		var actual = client.write(input(null));

		// then
		assertEquals(expected, actual);
		server.verify(postRequestedFor(urlPathEqualTo("/v1/messages"))
				.withHeader("anthropic-beta", containing("server-side-fallback-2026-07-01"))
				.withRequestBody(matchingJsonPath("$.model", equalTo(SCRIPT_MODEL)))
				.withRequestBody(matchingJsonPath("$.fallbacks", equalTo("default")))
				.withRequestBody(matchingJsonPath("$.output_config.effort", equalTo("medium")))
				.withRequestBody(matchingJsonPath("$.output_config.format.type", equalTo("json_schema")))
				.withRequestBody(matchingJsonPath("$.system", containing("Never reword, translate")))
				.withRequestBody(matchingJsonPath("$.system", containing("looks stays empty for the cast")))
				.withRequestBody(matchingJsonPath("$.system", containing("a question with its answer")))
				.withRequestBody(matchingJsonPath("$.system", containing("bare feet stay bare")))
				.withRequestBody(matchingJsonPath("$.system", containing("a reverse shot")))
				.withRequestBody(matchingJsonPath("$.system", containing("Required for a panel without dialog")))
				.withRequestBody(matchingJsonPath("$.system", containing("1-2 short English audio directions")))
				.withRequestBody(matchingJsonPath("$.messages[0].content", equalTo("""
						Panels: choose 2-10
						Request: only the insult
						Location: Assembly rooms - a crowded ballroom
						Time of day: EVENING
						Setting: Regency England

						Cast:
						- Darcy (also: Mr. Darcy), MALE, speaks; reference looks: male; dark wool great coat
						- Elizabeth, FEMALE

						Other characters of the book:
						- Jane

						<context_before>
						Before.
						</context_before>
						<scene>
						He looked at her. "She is tolerable."
						</scene>
						<context_after>
						After.
						</context_after>"""))));
	}

	@Test
	void write_requestedPanelCount_isSentAndAccepted() {
		// given
		stubMessage("end_turn", script(3));

		// when
		var actual = client.write(input(3));

		// then
		assertEquals(3, actual.result().panels().size());
		server.verify(postRequestedFor(urlPathEqualTo("/v1/messages"))
				.withRequestBody(matchingJsonPath("$.messages[0].content", containing("Panels: 3\n"))));
	}

	@ParameterizedTest(name = "{0} panels for requested {1}")
	@CsvSource(value = {"1, -", "11, -", "2, 3"}, nullValues = "-")
	void write_wrongPanelCount_shouldThrowException(int panels, Integer requested) {
		// given
		stubMessage("end_turn", script(panels));

		// when
		var exception = assertThrows(ExtractionException.class, () -> client.write(input(requested)));

		// then
		assertEquals("Model returned " + panels + " panels; expected " + (requested == null ? "2-10" : requested),
				exception.getMessage());
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("invalidLocations")
	void write_invalidLocations_shouldThrowException(String locations, String message) {
		// given
		stubMessage("end_turn", "{\"locations\":" + locations + ",\"panels\":[]}");

		// when
		var exception = assertThrows(ExtractionException.class, () -> client.write(input(null)));

		// then
		assertEquals(message, exception.getMessage());
	}

	static Stream<Arguments> invalidLocations() {
		var one = "{\"description\":\"a hall\"}";
		return Stream.of(
				Arguments.of("[]", "Model returned 0 locations; expected 1-3"),
				Arguments.of("[" + String.join(",", one, one, one, one) + "]", "Model returned 4 locations; expected 1-3"),
				Arguments.of("[{\"description\":\" \"}]", "Model returned a location with an empty description"));
	}

	@Test
	void write_panelLocationOutOfRange_shouldThrowException() {
		// given
		stubMessage("end_turn", "{" + LOCATIONS + ",\"panels\":[" + PANEL.formatted("WIDE", 0) + ","
								+ PANEL.formatted("WIDE", 1) + "]," + CONTINUITY + "}");

		// when
		var exception = assertThrows(ExtractionException.class, () -> client.write(input(null)));

		// then
		assertEquals("Model returned location 1 for panel 1; expected 0-0", exception.getMessage());
	}

	@ParameterizedTest
	@ValueSource(strings = {"refusal", "max_tokens"})
	void write_stoppedEarly_shouldThrowException(String stopReason) {
		stubMessage(stopReason, script(2));

		assertThrows(ExtractionException.class, () -> client.write(input(null)));
	}

	@Test
	void revise_sendsPreviousScriptAndProblemsAndParsesTheNewScript() {
		// given
		stubMessage("end_turn", script(2));
		var line = new ComicScript.Line("Darcy", "She is tolerable.", "coldly");
		var previous = new ComicScript(List.of(), List.of(new ComicScript.Panel(PanelShot.WIDE, PanelAspect.WIDE, 0,
				List.of(), "[A] bows", "", List.of(line), "", CameraFacing.BACK, "")), List.of());
		var issues = List.of(
				new ScriptReview.Issue(1, ScriptReview.Severity.BREAK, "Nobody asked.", " Add the question. "),
				new ScriptReview.Issue(2, ScriptReview.Severity.MINOR, "Ends early.", " "));

		// when
		var actual = client.revise(input(2), previous, issues);

		// then
		assertEquals(2, actual.result().panels().size());
		server.verify(postRequestedFor(urlPathEqualTo("/v1/messages"))
				.withRequestBody(matchingJsonPath("$.model", equalTo(SCRIPT_MODEL)))
				.withRequestBody(matchingJsonPath("$.system", containing("You adapt one scene")))
				.withRequestBody(matchingJsonPath("$.messages[0].content", containing("Panels: 2\n")))
				.withRequestBody(matchingJsonPath("$.messages[0].content", containing(
						"</context_after>\n\nThis script was written")))
				.withRequestBody(matchingJsonPath("$.messages[0].content", containing(
						"<previous_script>\n{\"locations\":[],\"panels\":[{\"shot\":\"WIDE\"")))
				.withRequestBody(matchingJsonPath("$.messages[0].content", containing("<problems>\n"
						+ "- Panel 1 (BREAK): Nobody asked. Fix: Add the question.\n- Panel 2 (MINOR): Ends early.\n"
						+ "</problems>"))));
	}

	@Test
	void revise_wrongPanelCount_shouldThrowException() {
		// given
		stubMessage("end_turn", script(3));
		var previous = new ComicScript(List.of(), List.of(), List.of());
		var input = input(2);

		// when
		var exception = assertThrows(ExtractionException.class, () -> client.revise(input, previous, List.of()));

		// then
		assertEquals("Model returned 3 panels; expected 2", exception.getMessage());
	}

	@Test
	void bean_isWiredWithTheMapperSpringBootProvides() {
		// given
		var properties = new AnthropicProperties("test-key", server.baseUrl(), "claude-haiku-5-5", 32000,
				new AnthropicProperties.Effort("medium", "low"), Duration.ofSeconds(30), 0, PRICING);
		var runner = new ApplicationContextRunner()
				.withConfiguration(AutoConfigurations.of(JacksonAutoConfiguration.class))
				.withBean(ClaudeStructuredCaller.class, () -> new ClaudeStructuredCaller(anthropicClient, properties))
				.withBean(ComicProperties.class, () -> new ComicProperties(SCRIPT_MODEL, "medium", "medium", PRICING,
						1500, 1, 4, IMAGE, SCRIPT_REVIEW, REVIEW))
				.withBean(ClaudeComicScriptClient.class);

		// when / then
		runner.run(context -> assertEquals(SCRIPT_MODEL, context.getBean(ClaudeComicScriptClient.class).model()));
	}

	@Test
	void model_returnsScriptModel() {
		assertEquals(SCRIPT_MODEL, client.model());
	}

	private static ComicScriptInput input(Integer panelCount) {
		return new ComicScriptInput("Before.", "He looked at her. \"She is tolerable.\"", "After.", "Assembly rooms",
				"a crowded ballroom", TimeOfDay.EVENING, "Regency England",
				List.of(new CastMember("Darcy", List.of("Mr. Darcy"), CharacterSex.MALE, true,
								"male; dark wool great coat "),
						new CastMember("Elizabeth", List.of(), CharacterSex.FEMALE, false, " ")),
				List.of(new RosterEntry("Jane", List.of())), "only the insult", panelCount);
	}

	private static String script(int panels) {
		var items = new StringBuilder();
		for (var i = 0; i < panels; i++) {
			items.append(i == 0 ? "" : ",").append(PANEL.formatted("ESTABLISHING", 0));
		}
		return "{" + LOCATIONS + ",\"panels\":[" + items + "]," + CONTINUITY + "}";
	}

	private void stubMessage(String stopReason, String outputJson) {
		var content = "[{\"type\":\"text\",\"text\":" + jsonString(outputJson) + "}]";
		server.stubFor(post(urlPathEqualTo("/v1/messages")).willReturn(aResponse()
				.withHeader("Content-Type", "application/json")
				.withBody("""
						{"id":"msg_test","type":"message","role":"assistant","model":"%s","content":%s,
						"stop_reason":"%s","stop_sequence":null,
						"usage":{"input_tokens":900,"output_tokens":400}}""".formatted(SCRIPT_MODEL, content,
						stopReason))));
	}

	private static String jsonString(String value) {
		return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"";
	}
}
