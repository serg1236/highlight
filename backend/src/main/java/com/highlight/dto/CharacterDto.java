package com.highlight.dto;

import com.highlight.entity.CharacterSex;
import com.highlight.voice.dto.CharacterVoiceDto;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CharacterDto {

	private Long id;

	private String canonicalName;

	private CharacterSex sex;

	private Integer firstOffset;

	private List<String> aliases;

	/**
	 * Highest READY version of the base portrait; null while the character has none.
	 */
	private Long portraitId;

	private List<ObservationDto> observations;

	/**
	 * The voice the character speaks with in narrated comics; null until it has one.
	 */
	private CharacterVoiceDto voice;
}
