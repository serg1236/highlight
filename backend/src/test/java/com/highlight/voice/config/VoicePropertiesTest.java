package com.highlight.voice.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.env.MockPropertySource;

import java.io.IOException;
import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class VoicePropertiesTest {

	@Test
	void bind_applicationYmlWithoutKey_disabledWithDefaults() throws IOException {
		// when
		var actual = bind(environment(new MockPropertySource()));

		// then
		assertFalse(actual.enabled());
		assertEquals("eleven_v4", actual.model());
		assertEquals("JBFqnCBsd6RMkjVDRZzb", actual.narratorVoiceId());
		assertFalse(actual.voices().male().isEmpty());
		assertFalse(actual.voices().female().isEmpty());
		assertFalse(actual.voices().neutral().isEmpty());
		assertTrue(actual.voices().male().stream().noneMatch(voice -> voice.id().equals(actual.narratorVoiceId())));
	}

	@Test
	void bind_withKey_enabled() throws IOException {
		// when
		var actual = bind(environment(new MockPropertySource().withProperty("highlight.voice.api-key", "key")));

		// then
		assertTrue(actual.enabled());
	}

	@Test
	void bind_keyWithoutNarrator_shouldThrowException() throws IOException {
		// given
		var environment = environment(new MockPropertySource()
				.withProperty("highlight.voice.api-key", "key")
				.withProperty("highlight.voice.narrator-voice-id", ""));

		// when
		var exception = assertThrows(BindException.class, () -> bind(environment));

		// then
		assertEquals("highlight.voice.narrator-voice-id must be set when highlight.voice.api-key is set",
				rootCause(exception).getMessage());
	}

	@Test
	void bind_applicationYml_castingDefaults() throws IOException {
		// when
		var actual = bind(environment(new MockPropertySource())).casting();

		// then
		assertEquals(new VoiceProperties.Casting(true, "claude-haiku-5-5", "medium", 20, 10, 25), actual);
	}

	@Test
	void casting_minAboveMax_shouldThrowException() {
		// when
		var exception = assertThrows(IllegalStateException.class,
				() -> new VoiceProperties.Casting(true, "claude-sonnet-5-5", "medium", 20, 30, 25));

		// then
		assertEquals("highlight.voice.casting.min-candidates must not exceed max-candidates", exception.getMessage());
	}

	@Test
	void pricing_cost() {
		assertEquals(new BigDecimal("0.004500"), new VoiceProperties.Pricing(new BigDecimal("0.30")).cost(15));
	}

	private static StandardEnvironment environment(MockPropertySource overrides) throws IOException {
		var environment = new StandardEnvironment();
		environment.getPropertySources().addFirst(overrides);
		new YamlPropertySourceLoader().load("application", new ClassPathResource("application.yml"))
				.forEach(source -> environment.getPropertySources().addLast(source));
		return environment;
	}

	private static VoiceProperties bind(StandardEnvironment environment) {
		return Binder.get(environment).bind("highlight.voice", VoiceProperties.class).get();
	}

	private static Throwable rootCause(Throwable throwable) {
		var cause = throwable;
		while (cause.getCause() != null) {
			cause = cause.getCause();
		}
		return cause;
	}
}
