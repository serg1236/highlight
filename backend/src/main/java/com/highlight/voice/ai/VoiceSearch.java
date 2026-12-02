package com.highlight.voice.ai;

/**
 * One search of the ElevenLabs voice library. Null or blank fields are not filtered on. There is deliberately no
 * language filter: any voice speaks any language the model supports, so the voice's own language never rules it out.
 *
 * @param search   free text matched against the voices' names and descriptions, e.g. "gravelly old pirate"
 * @param gender   {@code male}, {@code female} or {@code neutral}
 * @param age      {@code young}, {@code middle_aged} or {@code old}
 * @param accent   e.g. {@code british}; only when an accent is asked for
 * @param pageSize voices to fetch, at most 100
 */
public record VoiceSearch(String search, String gender, String age, String accent, int pageSize) {

	/**
	 * The same filters without the text, for when the text matches too few voices.
	 */
	public VoiceSearch withoutText() {
		return new VoiceSearch(null, gender, age, accent, pageSize);
	}

	/**
	 * Only the gender filter, the loosest search.
	 */
	public VoiceSearch byGenderOnly() {
		return new VoiceSearch(null, gender, null, null, pageSize);
	}
}
