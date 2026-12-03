package com.highlight.service.support;

import com.highlight.exception.ConflictException;
import com.highlight.repository.BookRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ArchivedBookGuardTest {

	private static final Long BOOK_ID = 42L;

	@Mock
	private BookRepository bookRepository;

	@InjectMocks
	private ArchivedBookGuard guard;

	@Test
	void requireNotArchived_archivedBook_shouldThrowException() {
		// given
		when(bookRepository.existsByIdAndArchivedAtIsNotNull(BOOK_ID)).thenReturn(true);
		var expected = "Book 42 is archived; return it to the shelf to change it";

		// when
		var actual = assertThrows(ConflictException.class, () -> guard.requireNotArchived(BOOK_ID)).getMessage();

		// then
		assertEquals(expected, actual);
	}

	@Test
	void requireNotArchived_bookOnShelf_passes() {
		// given
		when(bookRepository.existsByIdAndArchivedAtIsNotNull(BOOK_ID)).thenReturn(false);

		// when / then
		assertDoesNotThrow(() -> guard.requireNotArchived(BOOK_ID));
	}
}
