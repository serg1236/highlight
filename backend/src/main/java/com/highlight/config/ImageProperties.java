package com.highlight.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;

/**
 * Gemini image model connection and pricing ({@code highlight.image.*}). {@code parallelism} caps the image calls
 * running at once across all books.
 */
@Validated
@ConfigurationProperties(prefix = "highlight.image")
public record ImageProperties(
		@NotBlank String apiKey,
		@NotBlank String baseUrl,
		@NotBlank String model,
		@NotBlank String aspectRatio,
		@NotNull Duration timeout,
		@Positive int parallelism,
		@Valid @NotNull Pricing pricing) {

	/**
	 * Model prices in USD per one million tokens; image output is billed as output tokens.
	 */
	public record Pricing(
			@NotNull @PositiveOrZero BigDecimal input,
			@NotNull @PositiveOrZero BigDecimal output) {

		private static final BigDecimal ONE_MILLION = BigDecimal.valueOf(1_000_000);

		private static final int SCALE = 6;

		public BigDecimal cost(long inputTokens, long outputTokens) {
			return BigDecimal.valueOf(inputTokens).multiply(input)
					.add(BigDecimal.valueOf(outputTokens).multiply(output))
					.divide(ONE_MILLION, SCALE, RoundingMode.HALF_UP);
		}
	}
}
