package com.highlight.service.support;

import com.highlight.config.StorageProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Keeps images, and the audio clips of comic narration, in {@code <root>/book<bookId>/}. Files are written to a temporary file first and then moved into
 * place, so readers never see a partial image. File names are built here and checked before every read, so a path
 * from outside can never point elsewhere.
 */
@Slf4j
@Component
public class FileSystemImageStorage implements ImageStorage {

	private static final Map<String, String> EXTENSIONS = Map.of(
			"image/png", "png",
			"image/jpeg", "jpg",
			"image/webp", "webp",
			"audio/mpeg", "mp3");

	private static final String BASE_NAMES = "char_\\d+_\\d+_\\d+|comic_\\d+_bg"
											 + "|comic_\\d+_bg_\\d+_(back|front|left|right)"
											 + "|comic_\\d+_p\\d+_v\\d+|comic_\\d+_look_\\d+"
											 + "|comic_\\d+_p\\d+_(n|l\\d+)|char_\\d+_voice_[0-9a-f]{8}";

	private static final Pattern BASE_NAME = Pattern.compile(BASE_NAMES);

	private static final Pattern FILE_NAME = Pattern.compile("(" + BASE_NAMES + ")\\.(png|jpg|webp|mp3)");

	private final Path root;

	public FileSystemImageStorage(StorageProperties properties) {
		this.root = Path.of(properties.root()).toAbsolutePath().normalize();
		try {
			Files.createDirectories(root);
		} catch (IOException e) {
			throw new IllegalStateException("Cannot create image storage root " + root, e);
		}
		if (!Files.isWritable(root)) {
			throw new IllegalStateException("Image storage root " + root + " is not writable");
		}
		log.info("Image storage ready: root={}", root);
	}

	@Override
	public String store(Long bookId, Long characterId, int version, int storyOffset, byte[] bytes, String mimeType) {
		return store(bookId, "char_" + characterId + "_" + version + "_" + storyOffset, bytes, mimeType);
	}

	@Override
	public String store(Long bookId, String baseName, byte[] bytes, String mimeType) {
		if (baseName == null || !BASE_NAME.matcher(baseName).matches()) {
			throw new IllegalArgumentException("Invalid image name " + baseName);
		}
		var extension = EXTENSIONS.get(mimeType);
		if (extension == null) {
			throw new IllegalArgumentException("Unsupported image type " + mimeType);
		}
		var fileName = baseName + "." + extension;
		var directory = bookDirectory(bookId);
		try {
			Files.createDirectories(directory);
			var temporary = Files.createTempFile(directory, "upload-", ".part");
			try {
				Files.write(temporary, bytes);
				Files.move(temporary, directory.resolve(fileName), StandardCopyOption.ATOMIC_MOVE,
						StandardCopyOption.REPLACE_EXISTING);
			} finally {
				Files.deleteIfExists(temporary);
			}
		} catch (IOException e) {
			throw new UncheckedIOException("Cannot store image " + fileName + " of book " + bookId, e);
		}
		return fileName;
	}

	@Override
	public byte[] read(Long bookId, String fileName) {
		try {
			return Files.readAllBytes(resolve(bookId, fileName));
		} catch (IOException e) {
			throw new UncheckedIOException("Cannot read image " + fileName + " of book " + bookId, e);
		}
	}

	@Override
	public void delete(Long bookId, String fileName) {
		try {
			Files.deleteIfExists(resolve(bookId, fileName));
		} catch (IOException e) {
			throw new UncheckedIOException("Cannot delete image " + fileName + " of book " + bookId, e);
		}
	}

	@Override
	public void deleteComic(Long bookId, Long comicId) {
		var directory = bookDirectory(bookId);
		if (!Files.exists(directory)) {
			return;
		}
		var prefix = "comic_" + comicId + "_";
		try (var paths = Files.list(directory)) {
			for (var path : paths.filter(path -> path.getFileName().toString().startsWith(prefix)).toList()) {
				Files.delete(path);
			}
		} catch (IOException e) {
			throw new UncheckedIOException("Cannot delete images of comic " + comicId + " of book " + bookId, e);
		}
		log.info("Comic images deleted: bookId={}, comicId={}", bookId, comicId);
	}

	@Override
	public void deleteBook(Long bookId) {
		var directory = bookDirectory(bookId);
		if (!Files.exists(directory)) {
			return;
		}
		try (var paths = Files.walk(directory)) {
			for (var path : paths.sorted(Comparator.reverseOrder()).toList()) {
				Files.delete(path);
			}
		} catch (IOException e) {
			throw new UncheckedIOException("Cannot delete images of book " + bookId, e);
		}
		log.info("Book images deleted: bookId={}, directory={}", bookId, directory);
	}

	private Path bookDirectory(Long bookId) {
		return root.resolve("book" + bookId);
	}

	private Path resolve(Long bookId, String fileName) {
		if (fileName == null || !FILE_NAME.matcher(fileName).matches()) {
			throw new IllegalArgumentException("Invalid image file name " + fileName);
		}
		return bookDirectory(bookId).resolve(fileName);
	}
}
