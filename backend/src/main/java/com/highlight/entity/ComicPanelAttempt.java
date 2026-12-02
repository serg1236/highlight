package com.highlight.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * One drawing of a panel image and its review. Only the image's best-scored drawing is stored as a file.
 */
@Entity
@Table(name = "comic_panel_attempt")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ComicPanelAttempt {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private Long imageId;

	@Column(nullable = false)
	private int attempt;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private AttemptAction action;

	/**
	 * The score computed from the failed checks, 0-100; null when the review failed.
	 */
	private Integer score;

	/**
	 * Whether a checklist item failed critically; null when the review failed.
	 */
	private Boolean critical;

	/**
	 * One line per checklist item with what the review compared, e.g. "person-A-outfit: FAIL CRITICAL - wears a long
	 * coat [image 3: white nightshirt; panel: long dark coat]".
	 */
	private String review;

	private String repair;

	@Builder.Default
	@Column(nullable = false)
	private BigDecimal imageCostUsd = BigDecimal.ZERO;

	@Builder.Default
	@Column(nullable = false)
	private BigDecimal reviewCostUsd = BigDecimal.ZERO;

	@CreationTimestamp
	@Column(updatable = false)
	private Instant createdAt;
}
