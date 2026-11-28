package com.highlight.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * One reference image of a character. Its slot is {@code (characterId, storyOffset)}: offset 0 holds the base
 * portrait, any other offset a look that is valid from that point of the story. User edits add the next
 * {@code version} of a slot; consumers use the highest READY version.
 */
@Entity
@Table(name = "character_portrait")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CharacterPortrait {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private Long bookId;

	@Column(nullable = false)
	private Long characterId;

	/**
	 * Portrait whose image this one was edited from; null for a base portrait.
	 */
	private Long parentId;

	/**
	 * Style the image was drawn in; set when generation starts.
	 */
	private Long styleId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private PortraitKind kind;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private PortraitStatus status;

	@Column(nullable = false)
	private int storyOffset;

	@Column(nullable = false)
	private int version;

	/**
	 * English visual description the image was drawn from; an edit appends the user's change.
	 */
	private String description;

	private String userPrompt;

	/**
	 * True when the book never describes the character's appearance, so the looks are made up.
	 */
	private boolean invented;

	/**
	 * File name inside the book's folder of the image storage; set when the image is READY.
	 */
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
