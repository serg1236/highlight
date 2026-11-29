package com.highlight.entity;

import jakarta.persistence.*;
import lombok.*;

/**
 * A place a comic's panels play in, from the script; a scene where a character leaves and comes back has several.
 */
@Entity
@Table(name = "comic_location")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ComicLocation {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private Long comicId;

	/**
	 * The index panels refer to, from 0 in order of first appearance.
	 */
	private int locationIndex;

	/**
	 * Short English name, e.g. "corridor"; null when the script gave none.
	 */
	private String name;

	/**
	 * English description of the empty place the plates are drawn from.
	 */
	@Column(nullable = false)
	private String description;

	/**
	 * Where the fixed objects of the place are, e.g. "window: left wall; door: front wall"; null when the script gave
	 * none.
	 */
	private String roomLayout;
}
