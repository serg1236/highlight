package com.highlight.voice.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * The spoken audio of one narration segment of a comic: a panel's narration ({@code lineIndex} null) or one of its
 * dialog lines. A segment has at most one clip; when its text, voice or delivery changes, the clip is generated again
 * in place.
 */
@Entity
@Table(name = "comic_audio_clip")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ComicAudioClip {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private Long comicId;

	@Column(nullable = false)
	private Long bookId;

	@Column(nullable = false)
	private Long panelId;

	/**
	 * Dialog line of the panel; null for the panel's narration.
	 */
	private Integer lineIndex;

	@Column(nullable = false)
	private String voiceId;

	@Column(nullable = false)
	private String model;

	/**
	 * SHA-256 of what the clip says and how; the clip is out of date when the segment's current hash differs.
	 */
	@Column(nullable = false)
	private String textHash;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private AudioClipStatus status;

	private String fileName;

	private String mimeType;

	private Integer durationMs;

	private int characters;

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
