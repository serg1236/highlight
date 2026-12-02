package com.highlight.service.support;

import com.highlight.ai.PanelReview.Head;

import javax.imageio.ImageIO;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Optional;

/**
 * Cuts a head out of an image as an enlarged square PNG, because a face of about 100 pixels is too small to judge.
 */
final class HeadCropper {

	static final String MIME_TYPE = "image/png";

	/**
	 * Heads lower than this many pixels are too coarse to tell people apart.
	 */
	static final int MIN_HEAD_PIXELS = 60;

	static final int CROP_PIXELS = 600;

	/**
	 * Side of the crop relative to the head's longer side, so a slightly wrong box still holds the whole head.
	 */
	private static final double MARGIN_FACTOR = 1.5;

	/**
	 * Range of a head's height relative to its width. The lower edge is the least reliable of a box, so the height is
	 * brought into this range from the top.
	 */
	private static final double MIN_HEIGHT_FACTOR = 1.2;

	private static final double MAX_HEIGHT_FACTOR = 1.6;

	private HeadCropper() {
	}

	/**
	 * Empty when the box is degenerate, the head is too small or the image cannot be decoded.
	 */
	static Optional<byte[]> crop(byte[] image, Head head) {
		var decoded = decode(image);
		if (decoded == null) {
			return Optional.empty();
		}
		var left = Math.clamp(head.left(), 0, decoded.getWidth());
		var top = Math.clamp(head.top(), 0, decoded.getHeight());
		var width = Math.clamp(head.right(), 0, decoded.getWidth()) - left;
		var height = Math.clamp(head.bottom(), 0, decoded.getHeight()) - top;
		if (width <= 0 || height <= 0) {
			return Optional.empty();
		}
		height = (int) Math.round(Math.clamp(height, width * MIN_HEIGHT_FACTOR, width * MAX_HEIGHT_FACTOR));
		if (height < MIN_HEAD_PIXELS) {
			return Optional.empty();
		}
		var side = (int) Math.round(Math.max(width, height) * MARGIN_FACTOR);
		var area = new Rectangle(left + width / 2 - side / 2, top + height / 2 - side / 2, side, side)
				.intersection(new Rectangle(decoded.getWidth(), decoded.getHeight()));
		return Optional.of(enlarge(decoded.getSubimage(area.x, area.y, area.width, area.height)));
	}

	private static BufferedImage decode(byte[] image) {
		try {
			return ImageIO.read(new ByteArrayInputStream(image));
		} catch (IOException e) {
			return null;
		}
	}

	private static byte[] enlarge(BufferedImage head) {
		var scale = (double) CROP_PIXELS / Math.max(head.getWidth(), head.getHeight());
		var width = Math.max(1, (int) Math.round(head.getWidth() * scale));
		var height = Math.max(1, (int) Math.round(head.getHeight() * scale));
		var enlarged = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
		var graphics = enlarged.createGraphics();
		graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
		graphics.drawImage(head, 0, 0, width, height, null);
		graphics.dispose();
		var bytes = new ByteArrayOutputStream();
		try {
			ImageIO.write(enlarged, "png", bytes);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		return bytes.toByteArray();
	}
}
