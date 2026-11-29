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
	 * Which wall or side of the location the camera looks at, as the comic's room layout names it; null when unknown.
	 */
	private String cameraFacing;
}
