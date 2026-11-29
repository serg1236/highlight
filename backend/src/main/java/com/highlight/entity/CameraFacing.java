package com.highlight.entity;

/**
 * The side of a comic location a panel's camera looks at, seen from the location's establishing view: BACK is the
 * wall the establishing camera faces (straight ahead outdoors), FRONT the wall behind it.
 */
public enum CameraFacing {
	BACK("back wall"),
	FRONT("front wall"),
	LEFT("left wall"),
	RIGHT("right wall");

	private final String label;

	CameraFacing(String label) {
		this.label = label;
	}

	/**
	 * The side as the room layout names it, e.g. "left wall".
	 */
	public String label() {
		return label;
	}

	/**
	 * The side behind the camera when it faces this one.
	 */
	public CameraFacing opposite() {
		return switch (this) {
			case BACK -> FRONT;
			case FRONT -> BACK;
			case LEFT -> RIGHT;
			case RIGHT -> LEFT;
		};
	}
}
