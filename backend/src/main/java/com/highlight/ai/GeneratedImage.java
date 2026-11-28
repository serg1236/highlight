package com.highlight.ai;

/**
 * One image returned by the image model, with the tokens billed for the call. {@code outputTokens} includes
 * thinking tokens.
 */
public record GeneratedImage(byte[] bytes, String mimeType, long inputTokens, long outputTokens) {
}
