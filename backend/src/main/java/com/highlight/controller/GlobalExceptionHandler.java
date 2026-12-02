package com.highlight.controller;

import com.highlight.ai.ExtractionException;
import com.highlight.exception.BookParseException;
import com.highlight.exception.ConflictException;
import com.highlight.exception.InvalidRequestException;
import com.highlight.exception.NoMatchingSceneException;
import com.highlight.exception.ResourceNotFoundException;
import com.highlight.exception.UnsupportedBookFormatException;
import com.highlight.voice.ai.SpeechSynthesisException;
import com.highlight.voice.ai.VoiceCastingException;
import com.highlight.voice.ai.VoiceLibraryException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

	@ExceptionHandler({BookParseException.class, UnsupportedBookFormatException.class})
	public ProblemDetail handleBadBook(RuntimeException e) {
		log.warn("Rejected book upload: {}", e.getMessage());
		return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
	}

	@ExceptionHandler(ResourceNotFoundException.class)
	public ProblemDetail handleNotFound(ResourceNotFoundException e) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
	}

	@ExceptionHandler(InvalidRequestException.class)
	public ProblemDetail handleInvalidRequest(InvalidRequestException e) {
		log.warn("Rejected request: {}", e.getMessage());
		return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
	}

	@ExceptionHandler(ConflictException.class)
	public ProblemDetail handleConflict(ConflictException e) {
		log.warn("Rejected request: {}", e.getMessage());
		return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
	}

	@ExceptionHandler(NoMatchingSceneException.class)
	public ProblemDetail handleNoMatchingScene(NoMatchingSceneException e) {
		log.warn("Rejected comic request: {}", e.getMessage());
		return ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
	}

	/**
	 * A model call made while handling the request (the comic's scene selection) refused or returned nothing usable.
	 */
	@ExceptionHandler(ExtractionException.class)
	public ProblemDetail handleModelFailure(ExtractionException e) {
		log.error("Model call failed during request: {}", e.getMessage());
		return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY, e.getMessage());
	}

	/**
	 * A text-to-speech or voice library call, or the voice choice, made while handling the request failed.
	 */
	@ExceptionHandler({SpeechSynthesisException.class, VoiceLibraryException.class, VoiceCastingException.class})
	public ProblemDetail handleVoiceFailure(RuntimeException e) {
		log.error("Voice call failed during request: {}", e.getMessage());
		return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY, e.getMessage());
	}

	@ExceptionHandler(MaxUploadSizeExceededException.class)
	public ProblemDetail handleTooLarge(MaxUploadSizeExceededException e) {
		log.warn("Rejected book upload: {}", e.getMessage());
		return ProblemDetail.forStatusAndDetail(HttpStatus.CONTENT_TOO_LARGE, "The uploaded file is too large");
	}
}
