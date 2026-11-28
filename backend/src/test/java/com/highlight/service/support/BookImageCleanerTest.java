package com.highlight.service.support;

import com.highlight.event.BookDeletedEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.UncheckedIOException;
import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class BookImageCleanerTest {

	@Mock
	private ImageStorage imageStorage;

	@InjectMocks
	private BookImageCleaner cleaner;

	@Test
	void onBookDeleted_deletesBookImages() {
		cleaner.onBookDeleted(new BookDeletedEvent(3L));

		verify(imageStorage).deleteBook(3L);
	}

	@Test
	void onBookDeleted_storageFails_doesNotThrow() {
		doThrow(new UncheckedIOException(new IOException("busy"))).when(imageStorage).deleteBook(3L);

		assertDoesNotThrow(() -> cleaner.onBookDeleted(new BookDeletedEvent(3L)));
	}
}
