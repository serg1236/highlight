package com.highlight.voice.dto;

/**
 * State of a comic's narration as a whole.
 */
public enum NarrationStatus {
	/**
	 * Never voiced: no segment has a clip.
	 */
	NONE,
	/**
	 * Voices are being chosen for characters who have none; their clips are queued afterwards.
	 */
	CASTING,
	/**
	 * Some clips are queued or being generated.
	 */
	GENERATING,
	/**
	 * Every segment has a current clip.
	 */
	READY,
	/**
	 * Some segments have no clip or one whose text changed since; the others still play.
	 */
	OUTDATED,
	/**
	 * Some clips failed; voicing again retries them.
	 */
	FAILED
}
