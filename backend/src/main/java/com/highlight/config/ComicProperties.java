package com.highlight.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Comic generation settings ({@code highlight.comic.*}). The script is written by {@code scriptModel}, priced with
 * {@code scriptPricing}; the scene is picked from a prompt by the extraction model at {@code selectionEffort}.
 * {@code contextChars} of book text before and after the scene are sent with it, and {@code concurrentComics}
 * comics are generated at once.
 */
@Validated
@ConfigurationProperties(prefix = "highlight.comic")
public record ComicProperties(
		@NotBlank String scriptModel,
		@NotBlank String scriptEffort,
		@NotBlank String selectionEffort,
		@Valid @NotNull AnthropicProperties.Pricing scriptPricing,
		@PositiveOrZero int contextChars,
		@Positive int concurrentComics) {
}
