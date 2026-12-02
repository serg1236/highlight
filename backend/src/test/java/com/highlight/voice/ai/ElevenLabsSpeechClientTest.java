package com.highlight.voice.ai;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.highlight.voice.config.VoiceConfig;
import com.highlight.voice.config.VoiceProperties;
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

class ElevenLabsSpeechClientTest {

	private static final String MODEL = "eleven_v4";

	private static final String VOICE = "voice-1";

	private static final String ENDPOINT = "/v1/text-to-speech/" + VOICE + "/with-timestamps";

	private static final byte[] AUDIO = "mp3-bytes".getBytes(StandardCharsets.UTF_8);

	private WireMockServer server;

	private ElevenLabsSpeechClient client;

	@BeforeEach
	void setUp() {
		server = new WireMockServer(options().dynamicPort());
		server.start();
		var properties = new VoiceProperties("test-key", server.baseUrl(), MODEL, "mp3_44100_128",
				Duration.ofSeconds(10), 1, new VoiceProperties.Pricing(BigDecimal.ONE), "narrator",
				new VoiceProperties.Voices(List.of(new VoiceProperties.Voice("m", "M")),
						List.of(new VoiceProperties.Voice("f", "F")), List.of(new VoiceProperties.Voice("n", "N"))),
				new VoiceProperties.Casting(true, "claude-sonnet-5-5", "medium", 20, 10, 25), "Hi! My name is %s.");
		client = new ElevenLabsSpeechClient(new VoiceConfig().elevenLabsRestClient(properties), properties);
	}

	@AfterEach
	void tearDown() {
		server.stop();
	}

	@Test
	void synthesize_sendsAudioTagsAndReturnsAudioWithDuration() {
		// given
		server.stubFor(post(urlPathEqualTo(ENDPOINT)).willReturn(okJson("""
				{"audio_base64":"%s","alignment":{"characters":["H","i"],"character_start_times_seconds":[0.0,0.5],
				"character_end_times_seconds":[0.5,1.2345]},"normalized_alignment":null}"""
				.formatted(Base64.getEncoder().encodeToString(AUDIO)))));

		// when
		var actual = client.synthesize(VOICE, " Hi ", "Whispers, [frightened], angrily");

		// then
		assertArrayEquals(AUDIO, actual.bytes());
		assertEquals(new SynthesizedSpeech(actual.bytes(), "audio/mpeg", 1235, 26), actual);
		server.verify(postRequestedFor(urlPathEqualTo(ENDPOINT))
				.withQueryParam("output_format", equalTo("mp3_44100_128"))
				.withHeader("xi-api-key", equalTo("test-key"))
				.withRequestBody(equalToJson("""
						{"text":"[whispers] [frightened] Hi","model_id":"eleven_v4"}""")));
	}

	@Test
	void synthesize_noAlignment_returnsAudioWithoutDuration() {
		// given
		server.stubFor(post(urlPathEqualTo(ENDPOINT)).willReturn(okJson("""
				{"audio_base64":"%s"}""".formatted(Base64.getEncoder().encodeToString(AUDIO)))));

		// when
		var actual = client.synthesize(VOICE, "Hi", null);

		// then
		assertEquals(new SynthesizedSpeech(actual.bytes(), "audio/mpeg", null, 2), actual);
		server.verify(postRequestedFor(urlPathEqualTo(ENDPOINT))
				.withRequestBody(equalToJson("""
						{"text":"Hi","model_id":"eleven_v4"}""")));
	}

	@Test
	void synthesize_errorStatus_shouldThrowException() {
		// given
		server.stubFor(post(urlPathEqualTo(ENDPOINT)).willReturn(aResponse().withStatus(401)
				.withBody("{\"detail\":\"invalid_api_key\"}")));

		// when
		var exception = assertThrows(SpeechSynthesisException.class, () -> client.synthesize(VOICE, "Hi", null));

		// then
		assertEquals("ElevenLabs returned 401: {\"detail\":\"invalid_api_key\"}", exception.getMessage());
	}

	@Test
	void synthesize_emptyAudio_shouldThrowException() {
		// given
		server.stubFor(post(urlPathEqualTo(ENDPOINT)).willReturn(okJson("{\"audio_base64\":\"\"}")));

		// when
		var exception = assertThrows(SpeechSynthesisException.class, () -> client.synthesize(VOICE, "Hi", null));

		// then
		assertEquals("ElevenLabs returned no audio for voice voice-1", exception.getMessage());
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = {
			"whispers|'[whispers] '",
			"' Sadly ,  laughs '|'[sadly] [laughs] '",
			"a, b, c|'[a] [b] '",
			"' , '|''",
			"''|''"})
	void audioTags(String delivery, String expected) {
		assertEquals(expected, ElevenLabsSpeechClient.audioTags(delivery));
	}

	@Test
	void model() {
		assertEquals(MODEL, client.model());
	}
}
