package com.highlight.config;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.google.genai.Client;
import com.google.genai.types.HttpOptions;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;

@Configuration
@EnableAsync
@EnableConfigurationProperties({AnthropicProperties.class, ExtractionProperties.class, ImageProperties.class,
		PortraitProperties.class, StorageProperties.class, ComicProperties.class})
public class AppConfig {

	public static final String EXTRACTION_EXECUTOR = "extractionExecutor";

	public static final String PORTRAIT_EXECUTOR = "portraitExecutor";

	public static final String COMIC_EXECUTOR = "comicExecutor";

	private static final int PORTRAIT_QUEUE_CAPACITY = 1000;

	private static final int COMIC_QUEUE_CAPACITY = 100;

	@Bean(destroyMethod = "close")
	public AnthropicClient anthropicClient(AnthropicProperties properties) {
		return AnthropicOkHttpClient.builder()
				.apiKey(properties.apiKey())
				.baseUrl(properties.baseUrl())
				.timeout(properties.timeout())
				.maxRetries(properties.maxRetries())
				.build();
	}

	@Bean(name = EXTRACTION_EXECUTOR)
	public Executor extractionExecutor(ExtractionProperties properties) {
		var executor = new ThreadPoolTaskExecutor();
		executor.setThreadNamePrefix("extraction-");
		executor.setCorePoolSize(properties.concurrentBooks());
		executor.setMaxPoolSize(properties.concurrentBooks());
		executor.setQueueCapacity(100);
		executor.setWaitForTasksToCompleteOnShutdown(false);
		executor.initialize();
		return executor;
	}

	@Bean(destroyMethod = "close")
	public Client geminiClient(ImageProperties properties) {
		return Client.builder()
				.apiKey(properties.apiKey())
				.httpOptions(HttpOptions.builder()
						.baseUrl(properties.baseUrl())
						.timeout(Math.toIntExact(properties.timeout().toMillis()))
						.build())
				.build();
	}

	/**
	 * Runs single image jobs: portraits (the eager ones after extraction and those requested over the API) and the
	 * backgrounds and panels of comics. Its size caps the image calls running at once.
	 */
	@Bean(name = PORTRAIT_EXECUTOR)
	public Executor portraitExecutor(ImageProperties properties) {
		var executor = new ThreadPoolTaskExecutor();
		executor.setThreadNamePrefix("portrait-");
		executor.setCorePoolSize(properties.parallelism());
		executor.setMaxPoolSize(properties.parallelism());
		executor.setQueueCapacity(PORTRAIT_QUEUE_CAPACITY);
		executor.setWaitForTasksToCompleteOnShutdown(false);
		executor.initialize();
		return executor;
	}

	/**
	 * Runs one job per comic. A job waits for its portraits and panels on the portrait executor and never runs image
	 * calls itself, so the two pools cannot block each other.
	 */
	@Bean(name = COMIC_EXECUTOR)
	public Executor comicExecutor(ComicProperties properties) {
		var executor = new ThreadPoolTaskExecutor();
		executor.setThreadNamePrefix("comic-");
		executor.setCorePoolSize(properties.concurrentComics());
		executor.setMaxPoolSize(properties.concurrentComics());
		executor.setQueueCapacity(COMIC_QUEUE_CAPACITY);
		executor.setWaitForTasksToCompleteOnShutdown(false);
		executor.initialize();
		return executor;
	}
}
