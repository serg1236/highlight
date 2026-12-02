package com.highlight.entity;

import jakarta.persistence.*;
import lombok.*;

/**
 * The script of one panel. Its images are {@link ComicPanelImage} versions.
 */
@Entity
@Table(name = "comic_panel")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ComicPanel {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private Long comicId;

	/**
	 * Reading order, starting at 0.
	 */
	private int panelIndex;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private PanelShot shot;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private PanelAspect aspect;

	/**
	 * English description of what the panel shows; visible characters are named only by their labels (A, B, C).
	 */
	@Column(nullable = false)
	private String composition;

	/**
	 * English description of unnamed people in the panel; null when there are none.
	 */
	private String extras;

	/**
	 * Verbatim passage of the book the panel adapts.
	 */
	private String sourceQuote;

	private Integer sourceStart;

	private Integer sourceEnd;

	/**
	 * Index of the comic's location the panel shows.
	 */
	private int locationIndex;

	/**
	 * Which side of the location the camera looks at; null when the script did not say.
	 */
	@Enumerated(EnumType.STRING)
	private CameraFacing cameraFacing;

	/**
	 * The background plate the panel is drawn with; null when no plate shows its view.
	 */
	private Long backgroundId;

	/**
	 * Narrator's passage of the book that leads into the panel, in the book's language; spoken in audio narration and
	 * never lettered. Null when the dialog carries the panel.
	 */
	private String narration;
}
