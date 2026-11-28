package com.highlight.entity;

/**
 * How a portrait image was made.
 */
public enum PortraitKind {
	/**
	 * Generated from text: the character's base (master) image, at story offset 0.
	 */
	BASE,
	/**
	 * Edited from the base image to show the character's appearance and outfit from a later story offset.
	 */
	LOOK,
	/**
	 * Edited from another portrait following a user prompt; the next version of the same slot.
	 */
	EDIT
}
