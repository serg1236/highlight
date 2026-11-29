package com.highlight.ai;

import com.google.genai.Client;
import com.google.genai.types.*;
import com.highlight.config.ImageProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Gemini image model implementation (Nano Banana family) through the Gen AI SDK.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GeminiImageClient implements ImageGenerationClient {

	private final Client geminiClient;

	private final ImageProperties properties;

	@Override
	public GeneratedImage generateWith(String model, String prompt) {
		return generateWith(model, prompt, List.of(), properties.aspectRatio());
	}

	@Override
	public GeneratedImage editWith(String model, String prompt, SourceImage source) {
		return generateWith(model, prompt, List.of(source), properties.aspectRatio());
	}

	@Override
	public GeneratedImage generateWith(String model, String prompt, List<SourceImage> references,
									   String aspectRatio) {
		var parts = new ArrayList<Part>();
		references.forEach(reference -> parts.add(Part.fromBytes(reference.bytes(), reference.mimeType())));
		parts.add(Part.fromText(prompt));
		return call(model, Content.fromParts(parts.toArray(Part[]::new)), aspectRatio, references.size());
	}

	@Override
	public String model() {
		return properties.model();
	}

	private GeneratedImage call(String model, Content content, String aspectRatio, int referenceCount) {
		var config = GenerateContentConfig.builder()
				.responseModalities("TEXT", "IMAGE")
				.imageConfig(ImageConfig.builder().aspectRatio(aspectRatio))
				.build();
		var response = geminiClient.models.generateContent(model, content, config);
		var usage = response.usageMetadata();
		var inputTokens = usage.flatMap(GenerateContentResponseUsageMetadata::promptTokenCount).orElse(0);
		var outputTokens = usage.flatMap(GenerateContentResponseUsageMetadata::candidatesTokenCount).orElse(0)
						   + usage.flatMap(GenerateContentResponseUsageMetadata::thoughtsTokenCount).orElse(0);
		var image = imageOf(response, inputTokens, outputTokens);
		log.info("Gemini image call finished: model={}, references={}, aspectRatio={}, mimeType={}, bytes={}, "
				 + "inputTokens={}, outputTokens={}", model, referenceCount, aspectRatio, image.mimeType(),
				image.bytes().length, inputTokens, outputTokens);
		return image;
	}

	private static GeneratedImage imageOf(GenerateContentResponse response, long inputTokens, long outputTokens) {
		var blockReason = response.promptFeedback().flatMap(GenerateContentResponsePromptFeedback::blockReason);
		if (blockReason.isPresent()) {
			throw new ImageGenerationException("Prompt blocked: " + blockReason.get());
		}
		var candidate = response.candidates().orElse(List.of()).stream().findFirst()
				.orElseThrow(() -> new ImageGenerationException("Model returned no candidate"));
		var finishReason = candidate.finishReason().map(FinishReason::knownEnum).orElse(null);
		if (finishReason != null && finishReason != FinishReason.Known.STOP) {
			throw new ImageGenerationException("Model stopped with " + finishReason
											   + candidate.finishMessage().map(message -> ": " + message).orElse(""));
		}
		var parts = candidate.content().flatMap(Content::parts).orElse(List.of());
		return parts.stream()
				.flatMap(part -> part.inlineData().stream())
				.filter(blob -> blob.data().isPresent())
				.findFirst()
				.map(blob -> new GeneratedImage(blob.data().get(), blob.mimeType().orElse("image/png"), inputTokens,
						outputTokens))
				.orElseThrow(() -> new ImageGenerationException("Model returned no image" + textOf(parts)));
	}

	private static String textOf(List<Part> parts) {
		var text = parts.stream()
				.flatMap(part -> part.text().stream())
				.filter(Objects::nonNull)
				.map(String::strip)
				.filter(value -> !value.isEmpty())
				.reduce((first, second) -> first + " " + second);
		return text.map(value -> ": " + value).orElse("");
	}
}
