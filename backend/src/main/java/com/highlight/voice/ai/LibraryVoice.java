package com.highlight.voice.ai;

/**
 * A voice of the ElevenLabs voice library, as its search returns it.
 *
 * @param publicOwnerId owner of the shared voice, needed to add it to the account
 * @param description   free text by the voice's owner; may be null
 * @param language      the language the voice was recorded in; any voice can speak any supported language
 * @param descriptive   one-word character of the voice, e.g. {@code deep} or {@code raspy}
 * @param addedByUser   true when the voice is already in the account
 */
public record LibraryVoice(
		String voiceId,
		String publicOwnerId,
		String name,
		String description,
		String gender,
		String age,
		String accent,
		String language,
		String descriptive,
		String useCase,
		boolean addedByUser) {
}
