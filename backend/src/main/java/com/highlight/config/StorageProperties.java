package com.highlight.config;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * File storage of generated images ({@code highlight.storage.*}). Each book gets a {@code book<id>} folder under
 * {@code root}; the root is created at startup and must be writable.
 */
@Validated
@ConfigurationProperties(prefix = "highlight.storage")
public record StorageProperties(@NotBlank String root) {
}
