package com.highlight.voice.ai;

import java.util.List;

/**
 * Finds voices in the provider's public voice library and adds them to the account.
 */
public interface VoiceLibraryClient {

	/**
	 * @throws VoiceLibraryException when the call fails
	 */
	List<LibraryVoice> search(VoiceSearch search);

	/**
	 * Adds the library voice to the account so text to speech can use it.
	 *
	 * @return the voice id to synthesize with
	 * @throws VoiceLibraryException when the call fails or returns no voice id
	 */
	String addToAccount(LibraryVoice voice);
}
