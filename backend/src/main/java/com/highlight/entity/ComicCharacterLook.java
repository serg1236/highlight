package com.highlight.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * How a character looks in one comic's scene, from the script. When the look differs from the character's portrait,
 * a reference image of it is drawn once and used in every panel instead of the portrait.
 */
@Entity
@Table(name = "comic_character_look")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ComicCharacterLook {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private Long comicId;

	@Column(nullable = false)
	private Long bookId;

	@Column(nullable = false)
	private Long characterId;

	private String outfit;

	private String features;

	private String props;

	private boolean differsFromReference;

	/**
	 * Whether the scene gives the character another body, age or proportions than the portrait, so the look is drawn
	 * from text instead of edited from the portrait.
	 */
	private boolean bodyDiffers;

	/**
	 * The portrait the look image was drawn from; null when no image was drawn.
	 */
	private Long sourcePortraitId;

	/**
	 * Status of the look image; null when none is needed, because the portrait already fits or there is none.
	 */
	@Enumerated(EnumType.STRING)
	private ImageStatus status;

	private String fileName;

	private String mimeType;

	private String model;

	private long inputTokens;

	private long outputTokens;

	@Builder.Default
	@Column(nullable = false)
	private BigDecimal costUsd = BigDecimal.ZERO;

	private String errorMessage;

	@CreationTimestamp
	@Column(updatable = false)
	private Instant createdAt;

	@UpdateTimestamp
	private Instant updatedAt;
}
