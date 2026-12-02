package com.highlight.voice.ai;

/**
 * Turns one line of text into speech.
 */
public interface SpeechSynthesisClient {

	/**
	 * @param voiceId  the provider's voice
	 * @param text     the words to say, in any language
	 * @param delivery English directions for how to say them, separated by commas (e.g. "whispers, frightened");
	 *                 null or blank for a neutral delivery
	 * @throws SpeechSynthesisException when the call fails or returns no audio
	 */
	SynthesizedSpeech synthesize(String voiceId, String text, String delivery);

	/**
	 * The model every clip is generated with.
	 */
	String model();
}
