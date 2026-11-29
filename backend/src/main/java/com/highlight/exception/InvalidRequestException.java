package com.highlight.exception;

/**
 * The request asks for something the service does not offer, such as an image model that is not configured.
 */
public class InvalidRequestException extends RuntimeException {

	public InvalidRequestException(String message) {
		super(message);
	}
}
