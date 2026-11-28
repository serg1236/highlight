package com.highlight.exception;

/**
 * No scene of the book matches the request of a comic.
 */
public class NoMatchingSceneException extends RuntimeException {

	public NoMatchingSceneException(String message) {
		super(message);
	}
}
