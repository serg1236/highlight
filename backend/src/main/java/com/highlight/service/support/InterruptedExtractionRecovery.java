package com.highlight.service.support;

import com.highlight.entity.BookStatus;
import com.highlight.entity.PortraitStatus;
import com.highlight.repository.BookRepository;
import com.highlight.repository.CharacterPortraitRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;

/**
 * Jobs run in memory, so any book still waiting or extracting at startup, and any portrait still pending or
 * generating, was interrupted by a restart. An interrupted extraction fails the book. Interrupted portraits fail on
 * their own, and a book that was generating its portraits becomes READY, because its extracted data is complete.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InterruptedExtractionRecovery {

	static final String INTERRUPTED_MESSAGE = "Extraction was interrupted by an application restart";

	static final String PORTRAIT_INTERRUPTED_MESSAGE = "Portrait generation was interrupted by an application restart";

	private final BookRepository bookRepository;

	private final CharacterPortraitRepository portraitRepository;

	@EventListener(ApplicationReadyEvent.class)
	public void markInterruptedBooksFailed() {
		var books = bookRepository.findAllByStatusIn(List.of(BookStatus.UPLOADED,
				BookStatus.EXTRACTING_CHARACTERS, BookStatus.EXTRACTING_SCENES));
		for (var book : books) {
			book.setStatus(BookStatus.FAILED);
			book.setErrorMessage(INTERRUPTED_MESSAGE);
			log.warn("Marked interrupted extraction as failed: bookId={}", book.getId());
		}
		bookRepository.saveAll(books);
	}

	@EventListener(ApplicationReadyEvent.class)
	public void recoverInterruptedPortraits() {
		var portraits = portraitRepository.findAllByStatusIn(List.of(PortraitStatus.PENDING,
				PortraitStatus.GENERATING));
		for (var portrait : portraits) {
			portrait.setStatus(PortraitStatus.FAILED);
			portrait.setErrorMessage(PORTRAIT_INTERRUPTED_MESSAGE);
			log.warn("Marked interrupted portrait as failed: portraitId={}, bookId={}", portrait.getId(),
					portrait.getBookId());
		}
		portraitRepository.saveAll(portraits);
		for (var book : bookRepository.findAllByStatusIn(List.of(BookStatus.GENERATING_CHARACTERS))) {
			bookRepository.updateStatus(book.getId(), BookStatus.READY, PORTRAIT_INTERRUPTED_MESSAGE, Instant.now());
			log.warn("Book with interrupted portraits marked ready: bookId={}", book.getId());
		}
	}
}
