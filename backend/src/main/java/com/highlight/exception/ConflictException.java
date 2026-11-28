package com.highlight.exception;

/**
 * The request is valid but cannot be carried out in the resource's current state.
 */
public class ConflictException extends RuntimeException {

	public ConflictException(String message) {
		super(message);
	}
}
