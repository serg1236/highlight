package com.highlight.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * One drawn version of a panel. Regenerating a panel adds the next version; consumers use the highest READY one.
 */
@Entity
@Table(name = "comic_panel_image")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ComicPanelImage {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private Long panelId;

	@Column(nullable = false)
	private Long comicId;

	@Column(nullable = false)
	private Long bookId;

	@Column(nullable = false)
	private int version;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private ImageStatus status;

	/**
	 * Extra instruction given when the panel was regenerated; null for the first version.
	 */
	private String userPrompt;

	private String fileName;

	private String mimeType;

	private String model;

	private long inputTokens;

	private long outputTokens;

	@Builder.Default
	@Column(nullable = false)
	private BigDecimal costUsd = BigDecimal.ZERO;

	private String errorMessage;

	/**
	 * Review score (0-100) of the kept drawing; null when the panel was not reviewed or its review failed.
	 */
	private Integer reviewScore;

	/**
	 * Drawings made for this image, the first included; only the best-scored one is kept.
	 */
	@Builder.Default
	@Column(nullable = false)
	private int attempts = 1;

	/**
	 * Largest low-detail rectangle of the image, for speech bubbles, as fractions of its width and height from the
	 * top-left corner; all null when none was found.
	 */
	@Column(name = "bubble_x")
	private Double bubbleX;

	@Column(name = "bubble_y")
	private Double bubbleY;

	private Double bubbleWidth;

	private Double bubbleHeight;

	/**
	 * The reader's bubbles (or captions, when there is no bubble area), one per dialog line in line order; null until
	 * the reader edits them.
	 */
	@JdbcTypeCode(SqlTypes.JSON)
	private List<LetteringItem> lettering;

	@CreationTimestamp
	@Column(updatable = false)
	private Instant createdAt;

	@UpdateTimestamp
	private Instant updatedAt;
}
