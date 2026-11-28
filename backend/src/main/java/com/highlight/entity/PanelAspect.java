package com.highlight.entity;

/**
 * Shape of a comic panel, with the aspect ratio sent to the image model.
 */
public enum PanelAspect {
	SQUARE("1:1"),
	PORTRAIT("3:4"),
	LANDSCAPE("4:3"),
	WIDE("16:9");

	private final String ratio;

	PanelAspect(String ratio) {
		this.ratio = ratio;
	}

	public String ratio() {
		return ratio;
	}
}
