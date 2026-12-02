package com.highlight.voice.ai;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.highlight.voice.config.VoiceConfig;
import com.highlight.voice.config.VoiceProperties;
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

class ElevenLabsVoiceLibraryClientTest {

	private static final String SEARCH = "/v1/shared-voices";

	private static final LibraryVoice GRUFF = new LibraryVoice("lib-1", "owner-1", "Gruff Pete",
			"An old sea dog.", "male", "old", "british", "en", "gruff", "narrative_story", false);

	private WireMockServer server;

	private ElevenLabsVoiceLibraryClient client;

	@BeforeEach
	void setUp() {
		server = new WireMockServer(options().dynamicPort());
		server.start();
		var properties = new VoiceProperties("test-key", server.baseUrl(), "eleven_v4", "mp3_44100_128",
				Duration.ofSeconds(10), 1, new VoiceProperties.Pricing(BigDecimal.ONE), "narrator",
				new VoiceProperties.Voices(List.of(new VoiceProperties.Voice("m", "M")),
						List.of(new VoiceProperties.Voice("f", "F")), List.of(new VoiceProperties.Voice("n", "N"))),
				new VoiceProperties.Casting(true, "claude-sonnet-5-5", "medium", 20, 10, 25), "Hi! My name is %s.");
		client = new ElevenLabsVoiceLibraryClient(new VoiceConfig().elevenLabsRestClient(properties));
	}

	@AfterEach
	void tearDown() {
		server.stop();
	}

	@Test
	void search_parsesVoices() {
		// given
		server.stubFor(get(urlPathEqualTo(SEARCH)).willReturn(okJson("""
				{"voices":[{"voice_id":"lib-1","public_owner_id":"owner-1","name":"Gruff Pete",
				"description":"An old sea dog.","gender":"male","age":"old","accent":"british","language":"en",
				"descriptive":"gruff","use_case":"narrative_story","is_added_by_user":false,"cloned_by_count":7},
				{"voice_id":"lib-2","public_owner_id":"owner-2","name":"Mira","gender":"female","age":"young",
				"accent":"american","descriptive":"soft","use_case":"characters_animation","is_added_by_user":true}],
				"has_more":false}""")));
		var expected = List.of(GRUFF, new LibraryVoice("lib-2", "owner-2", "Mira", null, "female", "young",
				"american", null, "soft", "characters_animation", true));

		// when
		var actual = client.search(new VoiceSearch("old sailor", "male", "old", null, 20));

		// then
		assertEquals(expected, actual);
	}

	@Test
	void search_sendsOnlyGivenFiltersAndNeverLanguage() {
		// given
		server.stubFor(get(urlPathEqualTo(SEARCH)).willReturn(okJson("{\"voices\":[],\"has_more\":false}")));

		// when
		client.search(new VoiceSearch(" old sailor ", "male", null, "scottish", 20));

		// then
		server.verify(getRequestedFor(urlPathEqualTo(SEARCH))
				.withHeader("xi-api-key", equalTo("test-key"))
				.withQueryParam("page_size", equalTo("20"))
				.withQueryParam("sort", equalTo("usage_character_count_1y"))
				.withQueryParam("search", equalTo("old sailor"))
				.withQueryParam("gender", equalTo("male"))
				.withQueryParam("accent", equalTo("scottish"))
				.withoutQueryParam("age")
				.withoutQueryParam("language"));
	}

	@Test
	void search_noVoicesField_returnsEmpty() {
		// given
		server.stubFor(get(urlPathEqualTo(SEARCH)).willReturn(okJson("{\"has_more\":false}")));

		// when
		var actual = client.search(new VoiceSearch(null, null, null, null, 20));

		// then
		assertEquals(List.of(), actual);
	}

	@Test
	void search_errorStatus_shouldThrowException() {
		// given
		server.stubFor(get(urlPathEqualTo(SEARCH)).willReturn(aResponse().withStatus(401)
				.withBody("{\"detail\":\"invalid_api_key\"}")));

		// when
		var exception = assertThrows(VoiceLibraryException.class,
				() -> client.search(new VoiceSearch(null, null, null, null, 20)));

		// then
		assertEquals("ElevenLabs voice search returned 401: {\"detail\":\"invalid_api_key\"}", exception.getMessage());
	}

	@Test
	void addToAccount_sendsNameAndReturnsVoiceId() {
		// given
		server.stubFor(post(urlPathEqualTo("/v1/voices/add/owner-1/lib-1"))
				.withRequestBody(equalToJson("{\"new_name\":\"Gruff Pete\"}"))
				.willReturn(okJson("{\"voice_id\":\"acc-1\"}")));

		// when
		var actual = client.addToAccount(GRUFF);

		// then
		assertEquals("acc-1", actual);
	}

	@Test
	void addToAccount_noVoiceId_shouldThrowException() {
		// given
		server.stubFor(post(urlPathEqualTo("/v1/voices/add/owner-1/lib-1")).willReturn(okJson("{}")));

		// when
		var exception = assertThrows(VoiceLibraryException.class, () -> client.addToAccount(GRUFF));

		// then
		assertEquals("ElevenLabs returned no voice id when adding voice lib-1", exception.getMessage());
	}

	@Test
	void addToAccount_errorStatus_shouldThrowException() {
		// given
		server.stubFor(post(urlPathEqualTo("/v1/voices/add/owner-1/lib-1")).willReturn(aResponse().withStatus(400)
				.withBody("{\"detail\":\"voice_limit_reached\"}")));

		// when
		var exception = assertThrows(VoiceLibraryException.class, () -> client.addToAccount(GRUFF));

		// then
		assertEquals("ElevenLabs voice add returned 400: {\"detail\":\"voice_limit_reached\"}", exception.getMessage());
	}
}
