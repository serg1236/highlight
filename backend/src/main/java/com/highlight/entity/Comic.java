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
	 * English description of the empty location the background is drawn from.
	 */
	private String backgroundDescription;

	@Builder.Default
	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private ImageStatus backgroundStatus = ImageStatus.PENDING;

	private String backgroundFileName;

	private String backgroundMimeType;

	private Long styleId;

	private long inputTokens;

	private long outputTokens;

	/**
	 * Estimated cost of the Claude calls.
	 */
	@Builder.Default
	@Column(nullable = false)
	private BigDecimal costUsd = BigDecimal.ZERO;

	@Builder.Default
	@Column(nullable = false)
	private BigDecimal imageCostUsd = BigDecimal.ZERO;

	private String errorMessage;

	@CreationTimestamp
	@Column(updatable = false)
	private Instant createdAt;

	@UpdateTimestamp
	private Instant updatedAt;
}
