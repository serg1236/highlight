package com.highlight.service.support;

import com.highlight.config.StorageProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class FileSystemImageStorageTest {

	private static final byte[] IMAGE = "image".getBytes(StandardCharsets.UTF_8);

	@TempDir
	private Path root;

	private FileSystemImageStorage storage;

	@BeforeEach
	void setUp() {
		storage = new FileSystemImageStorage(new StorageProperties(root.resolve("images").toString()));
	}

	@ParameterizedTest
	@CsvSource({"image/png, char_7_2_0.png", "image/jpeg, char_7_2_0.jpg", "image/webp, char_7_2_0.webp"})
	void store_writesFileNamedAfterSlotIntoBookFolder(String mimeType, String expectedName) throws Exception {
		// when
		var fileName = storage.store(3L, 7L, 2, 0, IMAGE, mimeType);

		// then
		assertEquals(expectedName, fileName);
		var bookFolder = root.resolve("images").resolve("book3");
		assertArrayEquals(IMAGE, Files.readAllBytes(bookFolder.resolve(expectedName)));
		try (var files = Files.list(bookFolder)) {
			assertEquals(List.of(bookFolder.resolve(expectedName)), files.toList());
		}
	}

	@Test
	void store_existingName_replacesFile() {
		// given
		storage.store(3L, 7L, 1, 120, "old".getBytes(StandardCharsets.UTF_8), "image/png");

		// when
		var fileName = storage.store(3L, 7L, 1, 120, IMAGE, "image/png");

		// then
		assertArrayEquals(IMAGE, storage.read(3L, fileName));
	}

	@ParameterizedTest
	@ValueSource(strings = {"comic_5_bg", "comic_5_bg_0_left", "comic_5_bg_12_back", "comic_5_p0_v1",
			"comic_5_p9_v12", "comic_5_look_311", "char_7_2_0"})
	void store_baseName_writesFileWithExtension(String baseName) {
		// when
		var fileName = storage.store(3L, baseName, IMAGE, "image/png");

		// then
		assertEquals(baseName + ".png", fileName);
		assertArrayEquals(IMAGE, storage.read(3L, fileName));
	}

	@ParameterizedTest
	@ValueSource(strings = {"comic_5_p0_n", "comic_5_p3_l0", "comic_5_p3_l12", "char_7_voice_0a1b2c3d"})
	void store_narrationClip_writesMp3(String baseName) {
		// when
		var fileName = storage.store(3L, baseName, IMAGE, "audio/mpeg");

		// then
		assertEquals(baseName + ".mp3", fileName);
		assertArrayEquals(IMAGE, storage.read(3L, fileName));
	}

	@ParameterizedTest
	@ValueSource(strings = {"comic_5", "../comic_5_bg", "comic_x_bg", "panel_1", "comic_5_look_x", "comic_5_look_",
			"comic_5_bg_0", "comic_5_bg_0_up", "comic_5_bg_x_left", "comic_5_bg_0_LEFT", "comic_5_p0_l",
			"comic_5_p0_x1", "comic_5_n", "char_7_voice_", "char_7_voice_0A1B2C3D", "char_7_voice_0a1b2c3d4"})
	void store_invalidBaseName_shouldThrowException(String baseName) {
		assertThrows(IllegalArgumentException.class, () -> storage.store(3L, baseName, IMAGE, "image/png"));
	}

	@Test
	void deleteComic_removesOnlyThatComicsFiles() {
		// given
		var background = storage.store(3L, "comic_5_bg", IMAGE, "image/png");
		var panel = storage.store(3L, "comic_5_p0_v1", IMAGE, "image/png");
		var look = storage.store(3L, "comic_5_look_311", IMAGE, "image/png");
		var narration = storage.store(3L, "comic_5_p0_n", IMAGE, "audio/mpeg");
		var line = storage.store(3L, "comic_5_p0_l1", IMAGE, "audio/mpeg");
		var otherComic = storage.store(3L, "comic_51_p0_v1", IMAGE, "image/png");
		var portrait = storage.store(3L, 7L, 1, 0, IMAGE, "image/png");

		// when
		storage.deleteComic(3L, 5L);

		// then
		var bookFolder = root.resolve("images/book3");
		assertFalse(Files.exists(bookFolder.resolve(background)));
		assertFalse(Files.exists(bookFolder.resolve(panel)));
		assertFalse(Files.exists(bookFolder.resolve(look)));
		assertFalse(Files.exists(bookFolder.resolve(narration)));
		assertFalse(Files.exists(bookFolder.resolve(line)));
		assertTrue(Files.exists(bookFolder.resolve(otherComic)));
		assertTrue(Files.exists(bookFolder.resolve(portrait)));
	}

	@Test
	void deleteComic_missingFolder_doesNothing() {
		assertDoesNotThrow(() -> storage.deleteComic(99L, 5L));
	}

	@Test
	void store_unsupportedType_shouldThrowException() {
		assertThrows(IllegalArgumentException.class, () -> storage.store(3L, 7L, 1, 0, IMAGE, "image/gif"));
	}

	@ParameterizedTest
	@ValueSource(strings = {"../book4/char_1_1_0.png", "char_1_1_0.exe", "secret.txt"})
	void read_invalidName_shouldThrowException(String fileName) {
		assertThrows(IllegalArgumentException.class, () -> storage.read(3L, fileName));
	}

	@Test
	void delete_removesOnlyThatFile() {
		// given
		var kept = storage.store(3L, 7L, 1, 0, IMAGE, "image/png");
		var removed = storage.store(3L, 7L, 2, 0, IMAGE, "image/png");

		// when
		storage.delete(3L, removed);

		// then
		assertTrue(Files.exists(root.resolve("images/book3").resolve(kept)));
		assertFalse(Files.exists(root.resolve("images/book3").resolve(removed)));
	}

	@Test
	void deleteBook_removesFolderAndKeepsOtherBooks() {
		// given
		storage.store(3L, 7L, 1, 0, IMAGE, "image/png");
		var other = storage.store(4L, 8L, 1, 0, IMAGE, "image/png");

		// when
		storage.deleteBook(3L);

		// then
		assertFalse(Files.exists(root.resolve("images/book3")));
		assertArrayEquals(IMAGE, storage.read(4L, other));
	}

	@Test
	void deleteBook_missingFolder_doesNothing() {
		assertDoesNotThrow(() -> storage.deleteBook(99L));
	}

	@Test
	void constructor_rootIsFile_shouldThrowException() throws Exception {
		var file = Files.writeString(root.resolve("not-a-folder"), "x");

		assertThrows(IllegalStateException.class,
				() -> new FileSystemImageStorage(new StorageProperties(file.toString())));
	}
}
