package com.highlight.voice.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.util.List;

/**
 * ElevenLabs text-to-speech connection, pricing and voices ({@code highlight.voice.*}). Narration is off while
 * {@code apiKey} is blank; with a key, the narrator voice and every voice pool must be set, which is checked at
 * startup.
 *
 * @param parallelism     speech calls running at once across all comics
 * @param voices          fallback voices characters are cast from, by sex, when Claude cannot choose one; a
 *                        character keeps its voice until it is removed or replaced
 * @param casting         how Claude chooses voices from the ElevenLabs voice library
 * @param defaultGreeting test phrase of a voice with no greeting of its own; {@code %s} is the character's name
 */
@Validated
@ConfigurationProperties(prefix = "highlight.voice")
public record VoiceProperties(
		String apiKey,
		@NotBlank String baseUrl,
		@NotBlank String model,
		@NotBlank String outputFormat,
		@NotNull Duration timeout,
		@Positive int parallelism,
		@Valid @NotNull Pricing pricing,
		String narratorVoiceId,
		@Valid @NotNull Voices voices,
		@Valid @NotNull Casting casting,
		@NotBlank String defaultGreeting) {

	public VoiceProperties {
		if (apiKey != null && !apiKey.isBlank()) {
			if (narratorVoiceId == null || narratorVoiceId.isBlank()) {
				throw new IllegalStateException("highlight.voice.narrator-voice-id must be set when "
												+ "highlight.voice.api-key is set");
			}
			if (voices == null || voices.male().isEmpty() || voices.female().isEmpty() || voices.neutral().isEmpty()) {
				throw new IllegalStateException("highlight.voice.voices needs male, female and neutral voices when "
												+ "highlight.voice.api-key is set");
			}
		}
	}

	public boolean enabled() {
		return apiKey != null && !apiKey.isBlank();
	}

	/**
	 * Whether Claude chooses voices from the voice library; needs speech to be enabled.
	 */
	public boolean castingEnabled() {
		return enabled() && casting.enabled();
	}

	/**
	 * @param enabled        false casts every character from the configured pools
	 * @param model          Claude model that plans the library searches and chooses the voice
	 * @param effort         API effort of both calls ({@code low}, {@code medium}, {@code high}, ...)
	 * @param searchPageSize voices fetched per library search (at most 100)
	 * @param minCandidates  looser searches run while a character has fewer candidates than this
	 * @param maxCandidates  voices offered to the model per character, across its searches
	 */
	public record Casting(
			boolean enabled,
			@NotBlank String model,
			@NotBlank String effort,
			@Positive @Max(100) int searchPageSize,
			@Positive int minCandidates,
			@Positive int maxCandidates) {

		public Casting {
			if (minCandidates > maxCandidates) {
				throw new IllegalStateException("highlight.voice.casting.min-candidates must not exceed "
												+ "max-candidates");
			}
		}
	}

	/**
	 * Price in USD per 1000 characters sent to the model.
	 */
	public record Pricing(@NotNull @PositiveOrZero BigDecimal perThousandCharacters) {

		private static final BigDecimal ONE_THOUSAND = BigDecimal.valueOf(1000);

		private static final int SCALE = 6;

		public BigDecimal cost(int characters) {
			return BigDecimal.valueOf(characters).multiply(perThousandCharacters)
					.divide(ONE_THOUSAND, SCALE, RoundingMode.HALF_UP);
		}
	}

	public record Voices(@Valid List<Voice> male, @Valid List<Voice> female, @Valid List<Voice> neutral) {

		public Voices {
			male = male == null ? List.of() : List.copyOf(male);
			female = female == null ? List.of() : List.copyOf(female);
			neutral = neutral == null ? List.of() : List.copyOf(neutral);
		}
	}

	/**
	 * @param id   ElevenLabs voice id
	 * @param name readable name, for logs
	 */
	public record Voice(@NotBlank String id, String name) {
	}
}
