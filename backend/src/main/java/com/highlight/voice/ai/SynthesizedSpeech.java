package com.highlight.voice.ai;

/**
 * @param durationMs length of the audio; null when the provider sent no timing
 * @param characters characters billed for the call
 */
public record SynthesizedSpeech(byte[] bytes, String mimeType, Integer durationMs, int characters) {
}
