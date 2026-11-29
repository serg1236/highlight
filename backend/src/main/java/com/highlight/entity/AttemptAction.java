package com.highlight.entity;

/**
 * How a drawing of a panel image was made.
 */
public enum AttemptAction {
	/**
	 * The first drawing from the panel's prompt.
	 */
	GENERATE,
	/**
	 * The previous drawing, edited to fix the fault its review named.
	 */
	EDIT,
	/**
	 * Drawn again from the panel's prompt, told the previous drawing's faults.
	 */
	REDRAW
}
