package com.highlight.voice.dto;

import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CharacterVoiceRequest {

	/**
	 * What the voice should be like, e.g. "older, raspy, Scottish accent"; blank or absent to choose from the book
	 * alone.
	 */
	@Size(max = 500)
	private String prompt;
}
