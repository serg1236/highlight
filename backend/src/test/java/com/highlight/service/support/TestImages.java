package com.highlight.service.support;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Random;

/**
 * Synthetic images for tests of pixel analysis: seeded noise stands for a detailed drawing, filled rectangles for
 * margins, frame lines, bands and plain areas.
 */
public final class TestImages {

	public static final Color MINT = new Color(204, 226, 205);

	public static final Color BLACK = new Color(0, 0, 0);

	private TestImages() {
	}

	/**
	 * Random colours in every pixel, so no row, column or grid cell is plain.
	 */
	public static BufferedImage noise(int width, int height) {
		var random = new Random(42);
		var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
		for (var y = 0; y < height; y++) {
			for (var x = 0; x < width; x++) {
				image.setRGB(x, y, random.nextInt(0x1000000));
			}
		}
		return image;
	}

	/**
	 * Noise inside a {@code margin}-pixel mint margin and a {@code line}-pixel black frame line on all four sides.
	 */
	public static BufferedImage framed(int width, int height, int margin, int line) {
		var image = noise(width, height);
		fill(image, 0, 0, width, height, MINT);
		var inset = margin + line;
		fill(image, margin, margin, width - 2 * margin, height - 2 * margin, BLACK);
		var inner = noise(width - 2 * inset, height - 2 * inset);
		image.getGraphics().drawImage(inner, inset, inset, null);
		return image;
	}

	public static BufferedImage fill(BufferedImage image, int x, int y, int width, int height, Color color) {
		var graphics = image.createGraphics();
		try {
			graphics.setColor(color);
			graphics.fillRect(x, y, width, height);
		} finally {
			graphics.dispose();
		}
		return image;
	}

	public static byte[] png(BufferedImage image) {
		return write(image, "png");
	}

	public static byte[] jpeg(BufferedImage image) {
		return write(image, "jpeg");
	}

	public static BufferedImage read(byte[] bytes) {
		try {
			return ImageIO.read(new ByteArrayInputStream(bytes));
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static byte[] write(BufferedImage image, String format) {
		try {
			var out = new ByteArrayOutputStream();
			ImageIO.write(image, format, out);
			return out.toByteArray();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
