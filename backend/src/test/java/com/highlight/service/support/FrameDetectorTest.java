package com.highlight.service.support;

import com.highlight.ai.GeneratedImage;
import com.highlight.service.support.FrameDetector.Outcome;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Stream;

import static com.highlight.service.support.TestImages.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class FrameDetectorTest {

	private static final int WIDTH = 400;

	private static final int HEIGHT = 300;

	/**
	 * Content of a {@link TestImages#framed} 400 x 300 image with an 8 px margin and a 3 px line.
	 */
	private static final String FRAME_CONTENT = "content 378x278 at 11,11 of 400x300";

	private static final String FRAME_LINES = "frame line top, frame line right, frame line bottom, frame line left; ";

	private final FrameDetector detector = new FrameDetector();

	@Test
	void inspect_detailedDrawing_isCleanAndUnchanged() {
		// given
		var image = generated(png(noise(WIDTH, HEIGHT)), "image/png");

		// when
		var actual = detector.inspect(image);

		// then
		assertEquals(Outcome.CLEAN, actual.outcome());
		assertSame(image, actual.image());
	}

	@ParameterizedTest
	@MethodSource("croppedFrames")
	void inspect_thinFrame_cropsToAspectRatio(String name, BufferedImage drawn, String expectedReason, int expectedWidth,
											  int expectedHeight) {
		// given
		var image = generated(png(drawn), "image/png");

		// when
		var actual = detector.inspect(image);

		// then
		var cropped = read(actual.image().bytes());
		assertEquals(List.of(Outcome.CROPPED, expectedReason, expectedWidth, expectedHeight, "image/png", 100L, 1000L),
				List.of(actual.outcome(), actual.reason(), cropped.getWidth(), cropped.getHeight(),
						actual.image().mimeType(), actual.image().inputTokens(), actual.image().outputTokens()), name);
	}

	static Stream<Arguments> croppedFrames() {
		return Stream.of(
				Arguments.of("margin and line", framed(WIDTH, HEIGHT, 8, 3), FRAME_LINES + FRAME_CONTENT, 365, 274),
				Arguments.of("line at the very edge", framed(WIDTH, HEIGHT, 0, 3),
						FRAME_LINES + "content 394x294 at 3,3 of 400x300", 387, 290),
				Arguments.of("dark flat drawing behind the line",
						fill(framed(WIDTH, HEIGHT, 8, 3), 11, 11, WIDTH - 22, 40, new Color(60, 60, 60)),
						FRAME_LINES + FRAME_CONTENT, 365, 274),
				Arguments.of("plain wall in the drawing behind the frame",
						fill(framed(WIDTH, HEIGHT, 8, 3), 11, 11, WIDTH - 22, 60, new Color(150, 170, 150)),
						FRAME_LINES + FRAME_CONTENT, 365, 274));
	}

	@Test
	void inspect_marginWithoutLine_cropsMargin() {
		// given
		var drawn = fill(noise(WIDTH, HEIGHT), 0, 0, WIDTH, HEIGHT, MINT);
		drawn.getGraphics().drawImage(noise(WIDTH - 16, HEIGHT - 16), 8, 8, null);

		// when
		var actual = detector.inspect(generated(png(drawn), "image/png"));

		// then
		assertEquals(List.of(Outcome.CROPPED, "margin top, margin right, margin bottom, margin left; content 384x284 at "
											  + "8,8 of 400x300"), List.of(actual.outcome(), actual.reason()));
	}

	@Test
	void inspect_plainBandAtTop_isFramedAndUnchanged() {
		// given
		var image = generated(png(fill(noise(WIDTH, HEIGHT), 0, 0, WIDTH, 60, new Color(46, 48, 47))), "image/png");

		// when
		var actual = detector.inspect(image);

		// then
		assertEquals(List.of(Outcome.FRAMED, "plain band top; content 400x240 at 0,60 of 400x300"),
				List.of(actual.outcome(), actual.reason()));
		assertSame(image, actual.image());
	}

	@Test
	void inspect_bandAndLineWithFrameHiddenBehindIt_findsEverySide() {
		// given
		var drawn = framed(WIDTH, HEIGHT, 8, 3);
		fill(drawn, 0, 0, WIDTH, 60, new Color(98, 113, 96));
		fill(drawn, 8, 60, WIDTH - 16, 3, BLACK);

		// when
		var actual = detector.inspect(generated(png(drawn), "image/png"));

		// then
		assertEquals(List.of(Outcome.FRAMED, "frame line top, frame line right, frame line bottom, frame line left; "
											 + "content 378x226 at 11,63 of 400x300"),
				List.of(actual.outcome(), actual.reason()));
	}

	@Test
	void inspect_skyGradientAtTop_isClean() {
		// given
		var drawn = noise(WIDTH, HEIGHT);
		for (var row = 0; row < 60; row++) {
			fill(drawn, 0, row, WIDTH, 1, new Color(250 - row, 240 - row, 255 - row));
		}

		// when
		var actual = detector.inspect(generated(png(drawn), "image/png"));

		// then
		assertEquals(Outcome.CLEAN, actual.outcome());
	}

	@Test
	void inspect_framedJpeg_returnsJpeg() {
		// given
		var image = generated(jpeg(framed(WIDTH, HEIGHT, 8, 3)), "image/jpeg");

		// when
		var actual = detector.inspect(image);

		// then
		assertEquals(List.of(Outcome.CROPPED, "image/jpeg"), List.of(actual.outcome(), actual.image().mimeType()));
		assertEquals(365, read(actual.image().bytes()).getWidth(), 2);
	}

	@Test
	void inspect_notAnImage_isUnreadableAndUnchanged() {
		// given
		var image = generated("panel".getBytes(StandardCharsets.UTF_8), "image/png");

		// when
		var actual = detector.inspect(image);

		// then
		assertEquals(Outcome.UNREADABLE, actual.outcome());
		assertSame(image, actual.image());
	}

	private static GeneratedImage generated(byte[] bytes, String mimeType) {
		return new GeneratedImage(bytes, mimeType, 100, 1000);
	}
}
