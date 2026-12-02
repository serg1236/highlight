package com.highlight.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

/**
 * Comic generation settings ({@code highlight.comic.*}). The script is written by {@code scriptModel}, priced with
 * {@code scriptPricing}; the scene is picked from a prompt by the extraction model at {@code selectionEffort}.
 * {@code contextChars} of book text before and after the scene are sent with it, and {@code concurrentComics}
 * comics are generated at once. A comic draws at most {@code maxBackgrounds} empty-location plates, one per view
 * (a location seen from one side) its panels need. Comic images are drawn by {@code image.model}; a redraw may pick any of
 * {@code image.models}, each priced on its own. {@code scriptReview} checks the dialog of every new script and has it
 * repaired. {@code review} checks every drawn panel and fixes or redraws it.
 */
@Validated
@ConfigurationProperties(prefix = "highlight.comic")
public record ComicProperties(
		@NotBlank String scriptModel,
		@NotBlank String scriptEffort,
		@NotBlank String selectionEffort,
		@Valid @NotNull AnthropicProperties.Pricing scriptPricing,
		@PositiveOrZero int contextChars,
		@Positive int concurrentComics,
		@Min(1) @Max(4) int maxBackgrounds,
		@Valid @NotNull Image image,
		@Valid @NotNull ScriptReview scriptReview,
		@Valid @NotNull Review review) {

	/**
	 * @param model  the image model of new comics; must be one of {@code models}
	 * @param models the image models comics may be drawn with, with their prices
	 */
	public record Image(@NotBlank String model, @NotEmpty List<@Valid @NotNull ImageModel> models) {

		public Image {
			if (model != null && models != null && models.stream().noneMatch(listed -> model.equals(listed.name()))) {
				throw new IllegalArgumentException("highlight.comic.image.model " + model
												   + " is not listed in highlight.comic.image.models");
			}
		}

		public Optional<ImageModel> find(String name) {
			return models.stream().filter(listed -> listed.name().equals(name)).findFirst();
		}

		/**
		 * The configured default model.
		 */
		public ImageModel defaultModel() {
			return find(model).orElseThrow();
		}
	}

	/**
	 * The check-and-repair loop of comic scripts. The dialog of every new script is reviewed by {@code model}; a script
	 * whose conversation breaks is written again by the script model, up to {@code maxRepairs} times (0: the review is
	 * only logged).
	 */
	public record ScriptReview(
			boolean enabled,
			@NotBlank String model,
			@NotBlank String effort,
			@Valid @NotNull AnthropicProperties.Pricing pricing,
			@Min(0) @Max(3) int maxRepairs) {
	}

	/**
	 * The check-and-repair loop of comic panels. Every drawn panel is reviewed by {@code model} with vision; a panel
	 * with no critical failure and at least {@code acceptScore} is kept, otherwise it is edited (when the review names
	 * one fix) or drawn again, up to {@code maxAttempts} image calls per panel, and the best-scored drawing is kept.
	 * No more attempts are made once the comic's image cost reaches {@code maxImageCostPerComic} (0: no limit).
	 */
	public record Review(
			boolean enabled,
			@NotBlank String model,
			@NotBlank String effort,
			@Valid @NotNull AnthropicProperties.Pricing pricing,
			@Min(1) @Max(5) int maxAttempts,
			@Min(0) @Max(100) int acceptScore,
			@NotNull @PositiveOrZero BigDecimal maxImageCostPerComic) {
	}

	/**
	 * An image model comics may use, priced in USD per one million tokens.
	 */
	public record ImageModel(@NotBlank String name, @Valid @NotNull ImageProperties.Pricing pricing) {
	}
}
