package com.highlight.voice.ai;

/**
 * The speech call failed or returned no audio.
 */
public class SpeechSynthesisException extends RuntimeException {

	public SpeechSynthesisException(String message) {
		super(message);
	}

	public SpeechSynthesisException(String message, Throwable cause) {
		super(message, cause);
	}
}
