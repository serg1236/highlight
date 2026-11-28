package com.highlight.ai;

import com.anthropic.client.AnthropicClient;
import com.anthropic.models.beta.messages.BetaOutputConfig;
import com.anthropic.models.beta.messages.BetaStopReason;
import com.anthropic.models.messages.*;
import com.highlight.config.AnthropicProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Sends one Claude Messages API call with structured output, so the response always matches the record schema.
 * {@link #call} uses the configured model; {@link #callWithRefusalFallback} names its own model and lets the API
 * retry a refused request on a fallback model.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ClaudeStructuredCaller {

	static final String REFUSAL_FALLBACK_BETA = "server-side-fallback-2026-07-01";

	private final AnthropicClient anthropicClient;

	private final AnthropicProperties properties;

	/**
	 * @param effort the API effort level for this call, e.g. {@code low} or {@code medium}
	 * @throws ExtractionException when the model refuses, runs out of tokens or returns no content
	 */
	public <T> ExtractionResponse<T> call(String systemPrompt, String userMessage, Class<T> type, String effort) {
		var params = MessageCreateParams.builder()
				.model(properties.model())
				.maxTokens(properties.maxTokens())
				.system(systemPrompt)
				.outputConfig(StructuredOutputConfig.<T>builder()
						.effort(OutputConfig.Effort.of(effort))
						.format(type)
						.build())
				.addUserMessage(userMessage)
				.build();
		var response = anthropicClient.messages().create(params);
		var usage = new TokenUsage(response.usage().inputTokens(), response.usage().outputTokens());
		log.info("Claude call finished: type={}, effort={}, stopReason={}, inputTokens={}, outputTokens={}",
				type.getSimpleName(), effort, response.stopReason().orElse(null), usage.inputTokens(),
				usage.outputTokens());
		return new ExtractionResponse<>(resultOf(response, type), usage);
	}

	/**
	 * Calls {@code model} through the beta endpoint with server-side refusal fallbacks ({@code fallbacks:
	 * "default"}), so a request the model's safety classifiers decline is answered by a fallback model instead.
	 *
	 * @param effort the API effort level for this call, e.g. {@code low} or {@code medium}
	 * @throws ExtractionException when every model refuses, the output runs out of tokens or there is no content
	 */
	public <T> ExtractionResponse<T> callWithRefusalFallback(String model, String systemPrompt, String userMessage,
															 Class<T> type, String effort) {
		var params = com.anthropic.models.beta.messages.MessageCreateParams.builder()
				.model(model)
				.maxTokens(properties.maxTokens())
				.system(systemPrompt)
				.addBeta(REFUSAL_FALLBACK_BETA)
				.fallbacksDefault()
				.outputConfig(com.anthropic.models.beta.messages.StructuredOutputConfig.<T>builder()
						.effort(BetaOutputConfig.Effort.of(effort))
						.format(type)
						.build())
				.addUserMessage(userMessage)
				.build();
		var response = anthropicClient.beta().messages().create(params);
		var usage = new TokenUsage(response.usage().inputTokens(), response.usage().outputTokens());
		var stopReason = response.stopReason().orElse(null);
		log.info("Claude call finished: type={}, model={}, answeredBy={}, effort={}, stopReason={}, inputTokens={}, "
				 + "outputTokens={}", type.getSimpleName(), model, response.model(), effort, stopReason,
				usage.inputTokens(), usage.outputTokens());
		if (BetaStopReason.REFUSAL.equals(stopReason) || BetaStopReason.MAX_TOKENS.equals(stopReason)) {
			throw new ExtractionException("Model stopped with " + stopReason + " while producing "
										  + type.getSimpleName());
		}
		var result = response.content().stream()
				.flatMap(block -> block.text().stream())
				.map(textBlock -> textBlock.text())
				.findFirst()
				.orElseThrow(() -> new ExtractionException("Model returned no " + type.getSimpleName()));
		return new ExtractionResponse<>(result, usage);
	}

	private static <T> T resultOf(StructuredMessage<T> response, Class<T> type) {
		var stopReason = response.stopReason().orElse(null);
		if (StopReason.REFUSAL.equals(stopReason) || StopReason.MAX_TOKENS.equals(stopReason)) {
			throw new ExtractionException("Model stopped with " + stopReason + " while producing "
										  + type.getSimpleName());
		}
		return response.content().stream()
				.flatMap(block -> block.text().stream())
				.map(textBlock -> textBlock.text())
				.findFirst()
				.orElseThrow(() -> new ExtractionException("Model returned no " + type.getSimpleName()));
	}
}
