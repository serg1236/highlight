package com.highlight.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.env.MockPropertySource;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ComicPropertiesTest {

	@Test
	void bind_applicationYml_defaultModelIsListedWithItsPrice() throws IOException {
		// when
		var actual = bind(environment());

		// then
		var image = actual.image();
		assertEquals(List.of("gemini-3.1-flash-image", "gemini-3-pro-image"),
				image.models().stream().map(ComicProperties.ImageModel::name).toList());
		assertEquals(image.find(image.model()).orElseThrow(), image.defaultModel());
		assertEquals(0, new BigDecimal("30.00").compareTo(image.find("gemini-3.1-flash-image").orElseThrow()
				.pricing().output()));
		assertEquals(new ComicProperties.ScriptReview(true, "claude-sonnet-5-5", "medium", actual.scriptPricing(), 2),
				actual.scriptReview());
		var review = actual.review();
		assertEquals(new ComicProperties.Review(true, "claude-sonnet-5-5", "medium", actual.scriptPricing(), 3, 80,
				review.maxImageCostPerComic()), review);
		assertEquals(0, new BigDecimal("1.50").compareTo(review.maxImageCostPerComic()));
	}

	@Test
	void bind_defaultModelNotListed_shouldThrowException() throws IOException {
		// given
		var environment = environment();
		environment.getPropertySources().addFirst(new MockPropertySource()
				.withProperty("highlight.comic.image.model", "dall-e"));

		// when
		var exception = assertThrows(BindException.class, () -> bind(environment));

		// then
		assertEquals("highlight.comic.image.model dall-e is not listed in highlight.comic.image.models",
				rootCause(exception).getMessage());
	}

	private static StandardEnvironment environment() throws IOException {
		var environment = new StandardEnvironment();
		new YamlPropertySourceLoader().load("application", new ClassPathResource("application.yml"))
				.forEach(source -> environment.getPropertySources().addLast(source));
		return environment;
	}

	private static ComicProperties bind(StandardEnvironment environment) {
		return Binder.get(environment).bindOrCreate("highlight.comic", ComicProperties.class);
	}

	private static Throwable rootCause(Throwable throwable) {
		var cause = throwable;
		while (cause.getCause() != null) {
			cause = cause.getCause();
		}
		return cause;
	}
}
