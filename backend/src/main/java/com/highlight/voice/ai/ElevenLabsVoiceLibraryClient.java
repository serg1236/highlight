package com.highlight.voice.ai;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriBuilder;

import java.util.List;
import java.util.function.Supplier;

/**
 * ElevenLabs voice library: {@code GET /v1/shared-voices} searches it, most used voices first (the default order is
 * newest first, which favours untried uploads), {@code POST /v1/voices/add/{owner}/{voice}}
 * adds a voice to the account. Library voices do not use custom voice slots.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ElevenLabsVoiceLibraryClient implements VoiceLibraryClient {

	private static final int MAX_ERROR_BODY = 300;

	static final String SORT = "usage_character_count_1y";

	private final RestClient elevenLabsRestClient;

	@Override
	public List<LibraryVoice> search(VoiceSearch search) {
		var response = call("search", () -> elevenLabsRestClient.get()
				.uri(uri -> {
					uri.path("/v1/shared-voices").queryParam("page_size", search.pageSize()).queryParam("sort", SORT);
					optional(uri, "search", search.search());
					optional(uri, "gender", search.gender());
					optional(uri, "age", search.age());
					optional(uri, "accent", search.accent());
					return uri.build();
				})
				.retrieve()
				.body(SharedVoices.class));
		var voices = response == null || response.voices() == null ? List.<LibraryVoice>of()
				: response.voices().stream().map(SharedVoice::toLibraryVoice).toList();
		log.debug("Voice library searched: search={}, gender={}, age={}, accent={}, found={}", search.search(),
				search.gender(), search.age(), search.accent(), voices.size());
		return voices;
	}

	@Override
	public String addToAccount(LibraryVoice voice) {
		var response = call("add", () -> elevenLabsRestClient.post()
				.uri("/v1/voices/add/{publicOwnerId}/{voiceId}", voice.publicOwnerId(), voice.voiceId())
				.contentType(MediaType.APPLICATION_JSON)
				.body(new AddVoiceRequest(voice.name() == null ? voice.voiceId() : voice.name()))
				.retrieve()
				.body(AddedVoice.class));
		if (response == null || response.voiceId() == null || response.voiceId().isBlank()) {
			throw new VoiceLibraryException("ElevenLabs returned no voice id when adding voice " + voice.voiceId());
		}
		log.info("Library voice added to the account: voiceId={}, name={}, accountVoiceId={}", voice.voiceId(),
				voice.name(), response.voiceId());
		return response.voiceId();
	}

	private static void optional(UriBuilder uri, String name, String value) {
		if (value != null && !value.isBlank()) {
			uri.queryParam(name, value.strip());
		}
	}

	private static <T> T call(String action, Supplier<T> request) {
		try {
			return request.get();
		} catch (RestClientResponseException e) {
			throw new VoiceLibraryException("ElevenLabs voice " + action + " returned " + e.getStatusCode().value()
											+ ": " + truncate(e.getResponseBodyAsString()), e);
		} catch (RestClientException e) {
			throw new VoiceLibraryException("ElevenLabs voice " + action + " failed: " + e.getMessage(), e);
		}
	}

	private static String truncate(String body) {
		return body == null || body.length() <= MAX_ERROR_BODY ? body : body.substring(0, MAX_ERROR_BODY);
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record SharedVoices(List<SharedVoice> voices) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record SharedVoice(
			@JsonProperty("voice_id") String voiceId,
			@JsonProperty("public_owner_id") String publicOwnerId,
			String name,
			String description,
			String gender,
			String age,
			String accent,
			String language,
			String descriptive,
			@JsonProperty("use_case") String useCase,
			@JsonProperty("is_added_by_user") Boolean addedByUser) {

		LibraryVoice toLibraryVoice() {
			return new LibraryVoice(voiceId, publicOwnerId, name, description, gender, age, accent, language,
					descriptive, useCase, Boolean.TRUE.equals(addedByUser));
		}
	}

	record AddVoiceRequest(@JsonProperty("new_name") String newName) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record AddedVoice(@JsonProperty("voice_id") String voiceId) {
	}
}
