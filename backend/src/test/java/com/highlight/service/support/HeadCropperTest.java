package com.highlight.service.support;

import com.highlight.ai.PanelReview.Head;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HeadCropperTest {

	private static final int IMAGE_WIDTH = 1200;

	private static final int IMAGE_HEIGHT = 900;

	@Test
	void crop_headInsideImage_returnsEnlargedSquareAroundIt() throws IOException {
		// given
		var head = new Head("A", 1, 700, 200, 800, 350);

		// when
		var actual = read(HeadCropper.crop(image(head), head));

		// then
		assertEquals(List.of(600, 600, Color.RED, Color.WHITE), List.of(actual.getWidth(), actual.getHeight(),
				new Color(actual.getRGB(300, 300)), new Color(actual.getRGB(10, 10))));
	}

	@ParameterizedTest
	@ValueSource(ints = {201, 240, 800})
	void crop_unreliableBottomEdge_cropsHeadOfPlausibleHeight(int bottom) throws IOException {
		// given
		var drawn = new Head("A", 1, 700, 200, 800, 330);
		var box = new Head("A", 1, 700, 200, 800, bottom);

		// when
		var actual = read(HeadCropper.crop(image(drawn), box));

		// then
		assertEquals(Color.RED, new Color(actual.getRGB(actual.getWidth() / 2, actual.getHeight() / 2)));
	}

	@Test
	void crop_headAtEdge_keepsProportionsOfVisiblePart() throws IOException {
		// given
		var head = new Head("A", 1, 0, 0, 100, 150);

		// when
		var actual = read(HeadCropper.crop(image(head), head));

		// then: the crop of 225 pixels starts 62 left of and 37 above the image
		assertEquals(List.of(520, 600), List.of(actual.getWidth(), actual.getHeight()));
	}

	@ParameterizedTest
	@CsvSource({
			"700, 200, 730, 240",
			"700, 200, 700, 350",
			"800, 200, 700, 350",
			"700, 350, 800, 200",
			"1300, 200, 1400, 350"
	})
	void crop_tooSmallOrDegenerateBox_returnsEmpty(int left, int top, int right, int bottom) {
		// given
		var head = new Head("A", 1, left, top, right, bottom);

		// when
		var actual = HeadCropper.crop(image(new Head("A", 1, 0, 0, 1, 1)), head);

		// then
		assertEquals(Optional.empty(), actual);
	}

	@Test
	void crop_undecodableImage_returnsEmpty() {
		assertEquals(Optional.empty(), HeadCropper.crop("text".getBytes(StandardCharsets.UTF_8),
				new Head("A", 1, 700, 200, 800, 350)));
	}

	/**
	 * A white image with a red head.
	 */
	static byte[] image(Head head) {
		var image = new BufferedImage(IMAGE_WIDTH, IMAGE_HEIGHT, BufferedImage.TYPE_INT_RGB);
		var graphics = image.createGraphics();
		graphics.setColor(Color.WHITE);
		graphics.fillRect(0, 0, IMAGE_WIDTH, IMAGE_HEIGHT);
		graphics.setColor(Color.RED);
		graphics.fillRect(head.left(), head.top(), head.right() - head.left(), head.bottom() - head.top());
		graphics.dispose();
		var bytes = new ByteArrayOutputStream();
		try {
			ImageIO.write(image, "png", bytes);
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
		return bytes.toByteArray();
	}

	private static BufferedImage read(Optional<byte[]> crop) throws IOException {
		return ImageIO.read(new ByteArrayInputStream(crop.orElseThrow()));
	}
}
