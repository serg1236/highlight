package com.highlight.entity;

public enum BookStatus {
	UPLOADED,
	EXTRACTING_CHARACTERS,
	EXTRACTING_SCENES,
	/**
	 * Extraction is complete; the most significant characters get their base portraits.
	 */
	GENERATING_CHARACTERS,
	READY,
	FAILED
}
