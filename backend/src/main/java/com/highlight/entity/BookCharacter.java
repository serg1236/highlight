package com.highlight.entity;

import jakarta.persistence.*;
import lombok.*;

import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "book_character")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BookCharacter {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private Long bookId;

	@Column(nullable = false)
	private String canonicalName;

	@Builder.Default
	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private CharacterSex sex = CharacterSex.UNDEFINED;

	/**
	 * Offset of the earliest located observation; null when none could be located.
	 */
	private Integer firstOffset;

	/**
	 * Text-to-speech voice the character speaks with in every comic; null until the character first speaks.
	 */
	private String voiceId;

	/**
	 * Readable name of the voice; null when unknown.
	 */
	private String voiceName;

	/**
	 * What the voice sounds like, from the voice library.
	 */
	private String voiceDescription;

	/**
	 * Why Claude chose the voice; null for a voice cast from the configured pools.
	 */
	private String voiceReason;

	/**
	 * The user's wish the voice was chosen for; null when chosen from the book alone.
	 */
	private String voicePrompt;

	/**
	 * Test phrase in the book's language ("Hi! My name is ..."); null to use the default greeting.
	 */
	private String voiceGreeting;

	/**
	 * Stored audio of the greeting in the current voice; null until it is first played.
	 */
	private String voiceSampleFile;

	@Builder.Default
	@OneToMany(mappedBy = "character", cascade = CascadeType.ALL, orphanRemoval = true)
	@OrderBy("id")
	private List<CharacterAlias> aliases = new ArrayList<>();

	@Builder.Default
	@OneToMany(mappedBy = "character", cascade = CascadeType.ALL, orphanRemoval = true)
	@OrderBy("startOffset, id")
	private List<CharacterObservation> observations = new ArrayList<>();

	/**
	 * Forgets the voice and everything known about it.
	 */
	public void clearVoice() {
		voiceId = null;
		voiceName = null;
		voiceDescription = null;
		voiceReason = null;
		voicePrompt = null;
		voiceGreeting = null;
		voiceSampleFile = null;
	}

	public void addAlias(CharacterAlias alias) {
		alias.setCharacter(this);
		aliases.add(alias);
	}

	public void addObservation(CharacterObservation observation) {
		observation.setCharacter(this);
		observations.add(observation);
	}
}
