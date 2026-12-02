package com.highlight.voice.service.support;

/**
 * A voice chosen for a character, ready to be saved.
 *
 * @param voiceId  the account's voice id to synthesize with
 * @param greeting the test phrase in the book's language; null for the default greeting
 */
public record CastVoice(String voiceId, String name, String description, String reason, String prompt,
						String greeting) {
}
