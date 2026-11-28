package com.highlight.service.support;

import com.highlight.event.ComicDeletedEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.IOException;
import java.io.UncheckedIOException;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class ComicImageCleanerTest {

	@Mock
	private ImageStorage imageStorage;

	@InjectMocks
	private ComicImageCleaner cleaner;

	@Test
	void onComicDeleted_deletesComicImages() {
		cleaner.onComicDeleted(new ComicDeletedEvent(3L, 100L));

		verify(imageStorage).deleteComic(3L, 100L);
	}

	@Test
	void onComicDeleted_storageFails_doesNotThrow() {
		doThrow(new UncheckedIOException(new IOException("busy"))).when(imageStorage).deleteComic(3L, 100L);

		assertDoesNotThrow(() -> cleaner.onComicDeleted(new ComicDeletedEvent(3L, 100L)));
	}
}
