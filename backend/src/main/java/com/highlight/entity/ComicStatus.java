package com.highlight.entity;

/**
 * Pipeline step a comic is in. A comic is READY once every panel has finished, even when some panels failed; it is
 * FAILED when the script or the background failed, or when no panel could be drawn.
 */
public enum ComicStatus {
	PENDING,
	SCRIPTING,
	DRAWING_BACKGROUND,
	DRAWING_PANELS,
	READY,
	FAILED
}
