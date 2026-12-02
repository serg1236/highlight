package com.highlight.voice.ai;

/**
 * A call to the ElevenLabs voice library failed.
 */
public class VoiceLibraryException extends RuntimeException {

	public VoiceLibraryException(String message) {
		super(message);
	}

	public VoiceLibraryException(String message, Throwable cause) {
		super(message, cause);
	}
}
