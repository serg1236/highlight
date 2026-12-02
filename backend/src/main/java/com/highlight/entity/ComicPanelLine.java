package com.highlight.entity;

import jakarta.persistence.*;
import lombok.*;

/**
 * A verbatim dialog line shown in a panel, in the book's language. Speech bubbles are drawn from these.
 */
@Entity
@Table(name = "comic_panel_line")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ComicPanelLine {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private Long panelId;

	private int lineIndex;

	/**
	 * Speaking character; null for a speaker who is not in the character catalogue.
	 */
	private Long speakerCharacterId;

	/**
	 * Speaker as the script names them.
	 */
	private String speakerName;

	@Column(nullable = false)
	private String text;

	/**
	 * Location of the line in the book text; null when the quote could not be found.
	 */
	private Integer startOffset;

	private Integer endOffset;

	/**
	 * How the line is said, as English audio directions separated by commas (e.g. "whispers, frightened"); null for a
	 * neutral delivery.
	 */
	private String delivery;
}
