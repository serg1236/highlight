package com.highlight.voice.dto;

public enum SegmentStatus {
	/**
	 * No clip yet.
	 */
	MISSING,
	PENDING,
	GENERATING,
	READY,
	/**
	 * The clip plays, but the segment's text, voice or delivery changed since it was generated.
	 */
	STALE,
	FAILED
}
