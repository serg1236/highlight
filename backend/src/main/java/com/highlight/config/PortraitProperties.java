package com.highlight.config;

import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Which characters get a base portrait right after extraction ({@code highlight.portrait.*}): at most
 * {@code eagerCount} of those present in at least {@code minScenes} scenes with at least one located appearance,
 * clothing or role observation. Every other portrait is generated on request.
 */
@Validated
@ConfigurationProperties(prefix = "highlight.portrait")
public record PortraitProperties(
		@PositiveOrZero int eagerCount,
		@Positive int minScenes) {
}
