package com.highlight.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.Instant;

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

	@CreationTimestamp
	@Column(updatable = false)
	private Instant createdAt;

	@UpdateTimestamp
	private Instant updatedAt;
}
