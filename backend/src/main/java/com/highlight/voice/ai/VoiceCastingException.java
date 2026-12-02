package com.highlight.voice.ai;

/**
 * No voice could be chosen for a character.
 */
public class VoiceCastingException extends RuntimeException {

	public VoiceCastingException(String message) {
		super(message);
	}
}
