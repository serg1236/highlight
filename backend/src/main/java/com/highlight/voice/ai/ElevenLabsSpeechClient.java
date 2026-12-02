package com.highlight.voice.ai;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.highlight.voice.config.VoiceProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * ElevenLabs text to speech. Delivery directions become audio tags in front of the text ({@code [whispers] ...}),
 * which the v3 and v4 models act on. The timestamped endpoint is used because its character alignment gives the
 * clip's duration.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ElevenLabsSpeechClient implements SpeechSynthesisClient {

	static final String MIME_TYPE = "audio/mpeg";

	static final int MAX_DIRECTIONS = 2;

	private static final int MAX_ERROR_BODY = 300;

	private final RestClient elevenLabsRestClient;

	private final VoiceProperties properties;

	@Override
	public SynthesizedSpeech synthesize(String voiceId, String text, String delivery) {
		var input = audioTags(delivery) + text.strip();
		TimestampedSpeech response;
		try {
			response = elevenLabsRestClient.post()
					.uri(uri -> uri.path("/v1/text-to-speech/{voiceId}/with-timestamps")
							.queryParam("output_format", properties.outputFormat())
							.build(voiceId))
					.contentType(MediaType.APPLICATION_JSON)
					.body(new SpeechRequest(input, properties.model()))
					.retrieve()
					.body(TimestampedSpeech.class);
		} catch (RestClientResponseException e) {
			throw new SpeechSynthesisException("ElevenLabs returned " + e.getStatusCode().value() + ": "
											   + truncate(e.getResponseBodyAsString()), e);
		} catch (RestClientException e) {
			throw new SpeechSynthesisException("ElevenLabs call failed: " + e.getMessage(), e);
		}
		if (response == null || response.audioBase64() == null || response.audioBase64().isBlank()) {
			throw new SpeechSynthesisException("ElevenLabs returned no audio for voice " + voiceId);
		}
		var bytes = Base64.getDecoder().decode(response.audioBase64());
		var speech = new SynthesizedSpeech(bytes, MIME_TYPE, durationMs(response.alignment()), input.length());
		log.debug("Speech synthesized: voiceId={}, characters={}, durationMs={}", voiceId, speech.characters(),
				speech.durationMs());
		return speech;
	}

	@Override
	public String model() {
		return properties.model();
	}

	/**
	 * "whispers, Frightened" becomes "[whispers] [frightened] "; brackets inside a direction are dropped.
	 */
	static String audioTags(String delivery) {
		if (delivery == null || delivery.isBlank()) {
			return "";
		}
		return Arrays.stream(delivery.split(","))
				.map(direction -> direction.replaceAll("[\\[\\]]", "").strip().toLowerCase(Locale.ROOT))
				.filter(direction -> !direction.isEmpty())
				.limit(MAX_DIRECTIONS)
				.map(direction -> "[" + direction + "] ")
				.collect(Collectors.joining());
	}

	private static Integer durationMs(Alignment alignment) {
		if (alignment == null || alignment.characterEndTimesSeconds() == null
			|| alignment.characterEndTimesSeconds().isEmpty()) {
			return null;
		}
		var end = alignment.characterEndTimesSeconds().stream().mapToDouble(Double::doubleValue).max().orElse(0);
		return (int) Math.round(end * 1000);
	}

	private static String truncate(String body) {
		return body == null || body.length() <= MAX_ERROR_BODY ? body : body.substring(0, MAX_ERROR_BODY);
	}

	record SpeechRequest(String text, @JsonProperty("model_id") String modelId) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record TimestampedSpeech(@JsonProperty("audio_base64") String audioBase64, Alignment alignment) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record Alignment(@JsonProperty("character_end_times_seconds") List<Double> characterEndTimesSeconds) {
	}
}
