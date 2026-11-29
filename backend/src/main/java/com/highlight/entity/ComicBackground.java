package com.highlight.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * An empty plate of one comic location seen from one side, the reference of every panel of that view. A plate of a
 * location's secondary side is drawn from its primary plate, so both show the same room.
 */
@Entity
@Table(name = "comic_background")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ComicBackground {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private Long comicId;

	@Column(nullable = false)
	private Long bookId;

	private int locationIndex;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private CameraFacing facing;

	/**
	 * The primary plate this one is drawn from; null for a primary plate.
	 */
	private Long sourceBackgroundId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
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
