package com.highlight.voice.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.util.concurrent.Executor;

@Configuration
@EnableConfigurationProperties(VoiceProperties.class)
public class VoiceConfig {

	public static final String SPEECH_EXECUTOR = "speechExecutor";

	public static final String CASTING_EXECUTOR = "voiceCastingExecutor";

	private static final int SPEECH_QUEUE_CAPACITY = 1000;

	/**
	 * Client of the ElevenLabs API; every call times out after {@code highlight.voice.timeout}. HTTP/1.1, because the
	 * JDK client's cleartext HTTP/2 upgrade is refused by plain HTTP servers such as local proxies and test stubs.
	 */
	@Bean
	public RestClient elevenLabsRestClient(VoiceProperties properties) {
		var httpClient = HttpClient.newBuilder()
				.version(HttpClient.Version.HTTP_1_1)
				.connectTimeout(properties.timeout())
				.build();
		var requestFactory = new JdkClientHttpRequestFactory(httpClient);
		requestFactory.setReadTimeout(properties.timeout());
		return RestClient.builder()
				.baseUrl(properties.baseUrl())
				.requestFactory(requestFactory)
				.defaultHeader("xi-api-key", properties.apiKey() == null ? "" : properties.apiKey())
				.build();
	}

	/**
	 * Runs one speech call per narration clip. Its size caps the calls running at once, which keeps them under the
	 * concurrency limit of the ElevenLabs plan.
	 */
	@Bean(name = SPEECH_EXECUTOR)
	public Executor speechExecutor(VoiceProperties properties) {
		var executor = new ThreadPoolTaskExecutor();
		executor.setThreadNamePrefix("speech-");
		executor.setCorePoolSize(properties.parallelism());
		executor.setMaxPoolSize(properties.parallelism());
		executor.setQueueCapacity(SPEECH_QUEUE_CAPACITY);
		executor.setWaitForTasksToCompleteOnShutdown(false);
		executor.initialize();
		return executor;
	}

	/**
	 * Chooses voices for the characters of comics being voiced, one comic at a time, so characters of one book
	 * cast at the same time cannot be given the same voice.
	 */
	@Bean(name = CASTING_EXECUTOR)
	public Executor voiceCastingExecutor() {
		var executor = new ThreadPoolTaskExecutor();
		executor.setThreadNamePrefix("voice-casting-");
		executor.setCorePoolSize(1);
		executor.setMaxPoolSize(1);
		executor.setQueueCapacity(SPEECH_QUEUE_CAPACITY);
		executor.setWaitForTasksToCompleteOnShutdown(false);
		executor.initialize();
		return executor;
	}
}
