package com.highlight.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * A short comic drawn from one scene: an empty background of the location and 2-10 panels. Usage and cost cover
 * the scene selection, the script and every image of the comic, including regenerated panels.
 */
@Entity
@Table(name = "comic")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Comic {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private Long bookId;

	/**
	 * Scene the comic adapts; null once the scene was deleted.
	 */
	private Long sceneId;

	/**
	 * The user's request, used to pick the scene and passed to the script; null when only a scene was given.
	 */
	private String userPrompt;

	/**
	 * Panel count the user asked for; null lets the script choose between 2 and 10.
	 */
	private Integer requestedPanelCount;

	/**
	 * Why the scene matches the prompt; null when the scene was given.
	 */
	private String selectionReason;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private ComicStatus status;

	private String scriptModel;

	/**
	 * Image model of the comic's background, looks and panels; null for comics made before it was recorded, which use
	 * the configured default.
	 */
	private String imageModel;

	/**
	 * The comic this one was redrawn from; null for a comic with its own script.
	 */
	private Long sourceComicId;

	/**
	 * English description of the empty location the background is drawn from.
	 */
	private String backgroundDescription;

	@Builder.Default
	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private ImageStatus backgroundStatus = ImageStatus.PENDING;

	private String backgroundFileName;

	/**
	 * Where the fixed objects of the location are, e.g. "window: left wall; fireplace: right wall"; null when the
	 * script gave none.
	 */
	private String roomLayout;

	private String backgroundMimeType;

	private Long styleId;

	/**
	 * Usage totals change only through {@code ComicRepository.addUsage}, never through a save of the entity: image
	 * jobs add to them while other code saves a copy of the comic loaded earlier, which would overwrite their sums.
	 */
	@Column(updatable = false)
	private long inputTokens;

	@Column(updatable = false)
	private long outputTokens;

	/**
	 * Estimated cost of the Claude calls.
	 */
	@Builder.Default
	@Column(nullable = false, updatable = false)
	private BigDecimal costUsd = BigDecimal.ZERO;

	@Builder.Default
	@Column(nullable = false, updatable = false)
	private BigDecimal imageCostUsd = BigDecimal.ZERO;

	private String errorMessage;

	@CreationTimestamp
	@Column(updatable = false)
	private Instant createdAt;

	@UpdateTimestamp
	private Instant updatedAt;
}
