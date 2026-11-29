package com.highlight.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * A place a comic's panels play in.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ComicLocationDto {

	/**
	 * The index panels refer to, from 0.
	 */
	private int locationIndex;

	private String name;

	private String description;

	/**
	 * Where the fixed objects of the place are, which every panel keeps; null when the script gave none.
	 */
	private String roomLayout;
}
