package com.highlight.entity;

import jakarta.persistence.*;
import lombok.*;

/**
 * A named character visible in a panel, drawn from their portrait at the scene's offset.
 */
@Entity
@Table(name = "comic_panel_character")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ComicPanelCharacter {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private Long panelId;

	/**
	 * A, B or C, in the order the script lists the characters; the composition refers to them by it.
	 */
	@Column(nullable = false)
	private String label;

	/**
	 * Name the script gave the character.
	 */
	@Column(nullable = false)
	private String name;

	/**
	 * Matched character; null when the name matches no character of the book, or several.
	 */
	private Long characterId;

	/**
	 * Reference image used for the character; null when no portrait could be generated.
	 */
	private Long portraitId;

	/**
	 * English pose and expression, without names.
	 */
	private String pose;

	/**
	 * English looks sent to the image model when there is no portrait: the book's appearance and clothing of the
	 * character at the scene, or the script's description of a person missing from the catalogue. The same for
	 * every panel of the comic; null when nothing is known.
	 */
	private String description;
}
