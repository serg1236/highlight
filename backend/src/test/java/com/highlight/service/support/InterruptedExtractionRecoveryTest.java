package com.highlight.service.support;

import com.highlight.entity.Book;
import com.highlight.entity.BookStatus;
import com.highlight.entity.CharacterPortrait;
import com.highlight.entity.Comic;
import com.highlight.entity.ComicBackground;
import com.highlight.entity.ComicPanelImage;
import com.highlight.entity.ComicStatus;
import com.highlight.entity.ImageStatus;
import com.highlight.entity.PortraitStatus;
import com.highlight.repository.BookRepository;
import com.highlight.repository.CharacterPortraitRepository;
import com.highlight.repository.ComicBackgroundRepository;
import com.highlight.repository.ComicPanelImageRepository;
import com.highlight.repository.ComicRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InterruptedExtractionRecoveryTest {

	@Mock
	private BookRepository bookRepository;

	@Mock
	private CharacterPortraitRepository portraitRepository;

	@Mock
	private ComicRepository comicRepository;

	@Mock
	private ComicPanelImageRepository panelImageRepository;

	@Mock
	private ComicBackgroundRepository backgroundRepository;

	@InjectMocks
	private InterruptedExtractionRecovery recovery;

	@Test
	void recoverInterruptedComics_failsOpenComicsBackgroundsAndPanelImages() {
		// given
		var scripting = Comic.builder().id(1L).status(ComicStatus.SCRIPTING).build();
		var drawing = Comic.builder().id(2L).status(ComicStatus.DRAWING_PANELS).build();
		var comics = List.of(scripting, drawing);
		when(comicRepository.findAllByStatusIn(List.of(ComicStatus.PENDING, ComicStatus.SCRIPTING,
				ComicStatus.DRAWING_BACKGROUND, ComicStatus.DRAWING_PANELS))).thenReturn(comics);
		var image = ComicPanelImage.builder().id(5L).status(ImageStatus.GENERATING).build();
		when(panelImageRepository.findAllByStatusIn(List.of(ImageStatus.PENDING, ImageStatus.GENERATING)))
				.thenReturn(List.of(image));
		var background = ComicBackground.builder().id(7L).comicId(2L).status(ImageStatus.GENERATING).build();
		when(backgroundRepository.findAllByStatusIn(List.of(ImageStatus.PENDING, ImageStatus.GENERATING)))
				.thenReturn(List.of(background));

		// when
		recovery.recoverInterruptedComics();

		// then
		verify(comicRepository).saveAll(comics);
		verify(panelImageRepository).saveAll(List.of(image));
		verify(backgroundRepository).saveAll(List.of(background));
		var message = InterruptedExtractionRecovery.COMIC_INTERRUPTED_MESSAGE;
		assertEquals(List.of(ComicStatus.FAILED, message, ComicStatus.FAILED, message, ImageStatus.FAILED, message,
						ImageStatus.FAILED, message),
				List.of(scripting.getStatus(), scripting.getErrorMessage(), drawing.getStatus(),
						drawing.getErrorMessage(), image.getStatus(), image.getErrorMessage(), background.getStatus(),
						background.getErrorMessage()));
	}

	@Test
	void markInterruptedBooksFailed() {
		// given
		var uploaded = Book.builder().id(1L).status(BookStatus.UPLOADED).build();
		var characters = Book.builder().id(2L).status(BookStatus.EXTRACTING_CHARACTERS).build();
		var scenes = Book.builder().id(3L).status(BookStatus.EXTRACTING_SCENES).build();
		var books = List.of(uploaded, characters, scenes);
		when(bookRepository.findAllByStatusIn(List.of(BookStatus.UPLOADED, BookStatus.EXTRACTING_CHARACTERS,
				BookStatus.EXTRACTING_SCENES))).thenReturn(books);

		// when
		recovery.markInterruptedBooksFailed();

		// then
		verify(bookRepository).saveAll(books);
		assertEquals(List.of(BookStatus.FAILED, BookStatus.FAILED, BookStatus.FAILED),
				List.of(uploaded.getStatus(), characters.getStatus(), scenes.getStatus()));
		var message = InterruptedExtractionRecovery.INTERRUPTED_MESSAGE;
		assertEquals(List.of(message, message, message),
				List.of(uploaded.getErrorMessage(), characters.getErrorMessage(), scenes.getErrorMessage()));
	}

	@Test
	void recoverInterruptedPortraits_failsOpenPortraitsAndMarksBooksReady() {
		// given
		var pending = CharacterPortrait.builder().id(10L).bookId(4L).status(PortraitStatus.PENDING).build();
		var generating = CharacterPortrait.builder().id(11L).bookId(4L).status(PortraitStatus.GENERATING).build();
		var portraits = List.of(pending, generating);
		when(portraitRepository.findAllByStatusIn(List.of(PortraitStatus.PENDING, PortraitStatus.GENERATING)))
				.thenReturn(portraits);
		when(bookRepository.findAllByStatusIn(List.of(BookStatus.GENERATING_CHARACTERS)))
				.thenReturn(List.of(Book.builder().id(4L).status(BookStatus.GENERATING_CHARACTERS).build()));

		// when
		recovery.recoverInterruptedPortraits();

		// then
		verify(portraitRepository).saveAll(portraits);
		assertEquals(List.of(PortraitStatus.FAILED, PortraitStatus.FAILED),
				List.of(pending.getStatus(), generating.getStatus()));
		var message = InterruptedExtractionRecovery.PORTRAIT_INTERRUPTED_MESSAGE;
		assertEquals(List.of(message, message), List.of(pending.getErrorMessage(), generating.getErrorMessage()));
		verify(bookRepository).updateStatus(eq(4L), eq(BookStatus.READY), eq(message), any(Instant.class));
	}
}
