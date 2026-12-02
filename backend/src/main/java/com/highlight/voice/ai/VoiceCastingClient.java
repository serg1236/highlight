package com.highlight.voice.ai;

import com.highlight.ai.ExtractionResponse;

import java.util.List;
import java.util.Map;

/**
 * Chooses character voices from text alone, in two steps: what to search the voice library for, then which of the
 * found voices fits each character best.
 */
public interface VoiceCastingClient {

	ExtractionResponse<VoiceSearchPlan> planSearches(VoiceCastingInput input);

	/**
	 * @param candidates library voices found for each character, by character id
	 */
	ExtractionResponse<VoiceChoices> choose(VoiceCastingInput input, Map<Long, List<LibraryVoice>> candidates);
}
