package com.highlight.entity;

/**
 * Camera distance of a comic panel.
 */
public enum PanelShot {
	ESTABLISHING("establishing shot: the whole location, figures small"),
	WIDE("wide shot: full figures and their surroundings"),
	MEDIUM("medium shot: figures from the waist up"),
	CLOSE_UP("close-up: head and shoulders"),
	OVER_THE_SHOULDER("over-the-shoulder shot: one figure seen past another's shoulder");

	private final String description;

	PanelShot(String description) {
		this.description = description;
	}

	public String description() {
		return description;
	}
}
