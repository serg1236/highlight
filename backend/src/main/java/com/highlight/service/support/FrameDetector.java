package com.highlight.service.support;

import com.highlight.ai.GeneratedImage;
import org.springframework.stereotype.Component;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Finds borders, margins and plain bands that the image model drew around a comic image even though the prompt asked
 * for a full-bleed one, and crops them away when little is lost. It works on pixels only and peels the image from each
 * edge inwards:
 * <ul>
 *     <li>a <b>frame line</b>: a thin dark line that runs along the side, at the edge or after a plain margin;</li>
 *     <li>a <b>plain band</b>: a flat, single-colour strip covering at least {@link #MIN_BAND_SHARE} of the side; the
 *     plain rows after it (anti-aliasing, a frame line) are removed with it;</li>
 *     <li>a <b>margin</b>: a thin single-colour strip of about the same colour on all four sides.</li>
 * </ul>
 * A peeled side is finished: what follows is the drawing, which may well have a plain wall, a dark beam or sky. Later
 * passes only look at the sides not peeled yet, whose frame was hidden behind a band on another side.
 * <p>
 * A framed image is cropped to its content, then centre-cropped back to its aspect ratio. When that keeps less than
 * {@link #MIN_KEPT_CONTENT} of the drawing inside the frame, or less than {@link #MIN_KEPT_AREA} of the image, it is
 * reported as {@link Outcome#FRAMED} so the caller can draw it again.
 * A flat dark strip of {@link #MIN_BAND_SHARE} or more (such as a plain night sky) also counts as a band, so it may cost
 * one redraw.
 */
@Component
public class FrameDetector {

	/**
	 * A row or column is plain when at least this share of its pixels lies within {@link #PLAIN_TOLERANCE} of its
	 * median colour. Below 1, so a frame line crossing a thin margin at its ends still counts as plain.
	 */
	static final double PLAIN_SHARE = 0.9;

	/**
	 * Largest difference in any colour channel (0-255) from the median colour that still counts as the same colour;
	 * absorbs JPEG noise.
	 */
	static final int PLAIN_TOLERANCE = 24;

	/**
	 * Largest difference between the median colour of a band's first row and each of its rows.
	 */
	static final int BAND_COLOUR_RANGE = 12;

	static final double MIN_BAND_SHARE = 0.08;

	/**
	 * A frame line is darker than this luminance (0-255) and at least {@link #LINE_CONTRAST} darker than what is
	 * outside it.
	 */
	static final double LINE_LUMINANCE = 90;

	static final double LINE_CONTRAST = 40;

	/**
	 * Thickest frame line, as a share of the side, but never under {@link #MIN_LINE_THICKNESS} pixels.
	 */
	static final double MAX_LINE_SHARE = 0.015;

	static final int MIN_LINE_THICKNESS = 3;

	/**
	 * A margin is at least this many pixels and at most {@link #MAX_MARGIN_SHARE} of the side, with every side's colour
	 * within {@link #MARGIN_COLOUR_RANGE} of the others.
	 */
	static final int MIN_MARGIN = 3;

	static final double MAX_MARGIN_SHARE = 0.06;

	static final int MARGIN_COLOUR_RANGE = 30;

	/**
	 * Plain runs are followed at most this far into the image, as a share of the side.
	 */
	static final double MAX_SCAN_SHARE = 0.35;

	/**
	 * Least share of the drawing inside the frame kept after cropping back to the aspect ratio.
	 */
	static final double MIN_KEPT_CONTENT = 0.92;

	/**
	 * Least share of the whole image kept, so a cropped image is not much smaller than a drawn one.
	 */
	static final double MIN_KEPT_AREA = 0.75;

	/**
	 * Extra pixels cropped past a detected frame, for the anti-aliased edge of its line.
	 */
	static final int CROP_SAFETY = 2;

	/**
	 * Peeling stops after this many passes; a second pass finds a margin hidden behind a band on another side.
	 */
	private static final int MAX_PASSES = 3;

	private static final float JPEG_QUALITY = 0.92f;

	public enum Outcome {
		/**
		 * No frame found; the image is unchanged.
		 */
		CLEAN,
		/**
		 * A frame was cropped away; the image holds the cropped bytes.
		 */
		CROPPED,
		/**
		 * A frame was found but cropping would lose too much; the image is unchanged.
		 */
		FRAMED,
		/**
		 * The bytes are not a readable image; the image is unchanged.
		 */
		UNREADABLE
	}

	/**
	 * @param image  the image to use: cropped when {@code outcome} is CROPPED, otherwise the one inspected
	 * @param reason what was found and the content left inside it, e.g. "frame line top, margin left; content 980x700
	 *               at 12,40 of 1000x750"; null when CLEAN or UNREADABLE
	 */
	public record FrameCheck(Outcome outcome, GeneratedImage image, String reason) {
	}

	public FrameCheck inspect(GeneratedImage generated) {
		var image = read(generated.bytes());
		if (image == null) {
			return new FrameCheck(Outcome.UNREADABLE, generated, null);
		}
		var content = new Rect(0, 0, image.getWidth(), image.getHeight());
		var findings = new EnumMap<Side, String>(Side.class);
		var peeled = EnumSet.noneOf(Side.class);
		for (var pass = 0; pass < MAX_PASSES; pass++) {
			var insets = peel(image, content, findings, peeled);
			if (insets.isEmpty()) {
				break;
			}
			content = content.shrink(insets);
			peeled.addAll(insets.keySet());
		}
		if (findings.isEmpty()) {
			return new FrameCheck(Outcome.CLEAN, generated, null);
		}
		var reason = String.join(", ", findings.values()) + "; content " + content.width() + "x" + content.height()
					 + " at " + content.x() + "," + content.y() + " of " + image.getWidth() + "x" + image.getHeight();
		var safety = new EnumMap<Side, Integer>(Side.class);
		findings.keySet().forEach(side -> safety.put(side, CROP_SAFETY));
		var inside = content.shrink(safety);
		var kept = inside.withAspectOf(image.getWidth(), image.getHeight());
		if (kept.area() == 0 || (double) kept.area() / inside.area() < MIN_KEPT_CONTENT
			|| (double) kept.area() / ((long) image.getWidth() * image.getHeight()) < MIN_KEPT_AREA) {
			return new FrameCheck(Outcome.FRAMED, generated, reason);
		}
		var cropped = crop(image, kept, generated.mimeType());
		return new FrameCheck(Outcome.CROPPED, new GeneratedImage(cropped.bytes(), cropped.mimeType(),
				generated.inputTokens(), generated.outputTokens()), reason);
	}

	/**
	 * One pass over the four sides of {@code content}; records what it finds and returns the pixels to remove per side.
	 *
	 * @param peeled sides already peeled in an earlier pass, which are left alone
	 */
	private static Map<Side, Integer> peel(BufferedImage image, Rect content, Map<Side, String> findings,
										   Set<Side> peeled) {
		var runs = new EnumMap<Side, List<LineStats>>(Side.class);
		for (var side : Side.values()) {
			runs.put(side, plainRun(image, content, side));
		}
		var insets = new EnumMap<Side, Integer>(Side.class);
		for (var side : Side.values()) {
			if (peeled.contains(side)) {
				continue;
			}
			var run = runs.get(side);
			var depth = side.depth(content);
			var lineEnd = frameLineEnd(run, depth);
			if (lineEnd > 0) {
				insets.put(side, lineEnd);
				findings.putIfAbsent(side, "frame line " + side.label);
			}
			if (flatPrefix(run) >= MIN_BAND_SHARE * depth) {
				insets.merge(side, run.size(), Math::max);
				findings.putIfAbsent(side, "plain band " + side.label);
			}
		}
		if (peeled.isEmpty() && isMargin(runs, content)) {
			for (var side : Side.values()) {
				insets.merge(side, flatPrefix(runs.get(side)), Math::max);
				findings.putIfAbsent(side, "margin " + side.label);
			}
		}
		return insets;
	}

	/**
	 * Statistics of the plain rows (or columns) from the side inwards, up to the first one that is not plain.
	 */
	private static List<LineStats> plainRun(BufferedImage image, Rect content, Side side) {
		var run = new ArrayList<LineStats>();
		var limit = (int) (side.depth(content) * MAX_SCAN_SHARE);
		for (var index = 0; index < limit; index++) {
			var stats = side.stats(image, content, index);
			if (stats.plainShare() < PLAIN_SHARE) {
				break;
			}
			run.add(stats);
		}
		return run;
	}

	/**
	 * The number of lines up to the end of the first thin dark line in the run, or 0 when there is none. The line
	 * starts at the edge or after something at least {@link #LINE_CONTRAST} lighter, and ends where the run ends or
	 * something {@link #LINE_CONTRAST} lighter than its darkest line starts, so a dark drawing right behind the line
	 * does not make it look thick.
	 */
	private static int frameLineEnd(List<LineStats> run, int depth) {
		var maxThickness = Math.max(MIN_LINE_THICKNESS, (int) Math.round(depth * MAX_LINE_SHARE));
		for (var start = 0; start < run.size(); start++) {
			var luminance = run.get(start).luminance();
			if (luminance >= LINE_LUMINANCE
				|| (start > 0 && run.get(start - 1).luminance() - luminance < LINE_CONTRAST)) {
				continue;
			}
			var darkest = luminance;
			var end = start + 1;
			while (end < run.size() && run.get(end).luminance() < Math.min(LINE_LUMINANCE, darkest + LINE_CONTRAST)) {
				darkest = Math.min(darkest, run.get(end).luminance());
				end++;
			}
			if (end - start <= maxThickness) {
				return end;
			}
			start = end - 1;
		}
		return 0;
	}

	/**
	 * The number of leading lines of the run with the colour of its first line.
	 */
	private static int flatPrefix(List<LineStats> run) {
		var length = 0;
		while (length < run.size() && run.get(length).distance(run.getFirst()) <= BAND_COLOUR_RANGE) {
			length++;
		}
		return length;
	}

	private static boolean isMargin(Map<Side, List<LineStats>> runs, Rect content) {
		for (var side : Side.values()) {
			var margin = flatPrefix(runs.get(side));
			if (margin < MIN_MARGIN || margin > MAX_MARGIN_SHARE * side.depth(content)) {
				return false;
			}
		}
		var top = runs.get(Side.TOP).getFirst();
		return runs.values().stream().allMatch(run -> run.getFirst().distance(top) <= MARGIN_COLOUR_RANGE);
	}

	private static BufferedImage read(byte[] bytes) {
		try {
			return bytes == null ? null : ImageIO.read(new ByteArrayInputStream(bytes));
		} catch (IOException e) {
			return null;
		}
	}

	private static Encoded crop(BufferedImage image, Rect rect, String mimeType) {
		var png = "image/png".equalsIgnoreCase(mimeType);
		var type = png && image.getColorModel().hasAlpha() ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
		var cropped = new BufferedImage(rect.width(), rect.height(), type);
		var graphics = cropped.createGraphics();
		try {
			graphics.drawImage(image.getSubimage(rect.x(), rect.y(), rect.width(), rect.height()), 0, 0, null);
		} finally {
			graphics.dispose();
		}
		try {
			return png ? new Encoded(writePng(cropped), "image/png") : new Encoded(writeJpeg(cropped), "image/jpeg");
		} catch (IOException e) {
			throw new UncheckedIOException("Could not encode the cropped image", e);
		}
	}

	private static byte[] writePng(BufferedImage image) throws IOException {
		var out = new ByteArrayOutputStream();
		ImageIO.write(image, "png", out);
		return out.toByteArray();
	}

	private static byte[] writeJpeg(BufferedImage image) throws IOException {
		var writer = ImageIO.getImageWritersByFormatName("jpeg").next();
		var out = new ByteArrayOutputStream();
		try (var stream = ImageIO.createImageOutputStream(out)) {
			writer.setOutput(stream);
			var param = writer.getDefaultWriteParam();
			param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
			param.setCompressionQuality(JPEG_QUALITY);
			writer.write(null, new IIOImage(image, null, null), param);
		} finally {
			writer.dispose();
		}
		return out.toByteArray();
	}

	private record Encoded(byte[] bytes, String mimeType) {
	}

	/**
	 * The median colour of one row or column and the share of its pixels close to it.
	 */
	private record LineStats(int red, int green, int blue, double plainShare) {

		double luminance() {
			return 0.299 * red + 0.587 * green + 0.114 * blue;
		}

		int distance(LineStats other) {
			return Math.max(Math.abs(red - other.red), Math.max(Math.abs(green - other.green),
					Math.abs(blue - other.blue)));
		}

		static LineStats of(int[] pixels) {
			var reds = new int[256];
			var greens = new int[256];
			var blues = new int[256];
			for (var pixel : pixels) {
				reds[(pixel >> 16) & 0xFF]++;
				greens[(pixel >> 8) & 0xFF]++;
				blues[pixel & 0xFF]++;
			}
			var red = median(reds, pixels.length);
			var green = median(greens, pixels.length);
			var blue = median(blues, pixels.length);
			var close = 0;
			for (var pixel : pixels) {
				if (Math.abs(((pixel >> 16) & 0xFF) - red) <= PLAIN_TOLERANCE
					&& Math.abs(((pixel >> 8) & 0xFF) - green) <= PLAIN_TOLERANCE
					&& Math.abs((pixel & 0xFF) - blue) <= PLAIN_TOLERANCE) {
					close++;
				}
			}
			return new LineStats(red, green, blue, pixels.length == 0 ? 0 : (double) close / pixels.length);
		}

		private static int median(int[] histogram, int count) {
			var seen = 0;
			for (var value = 0; value < histogram.length; value++) {
				seen += histogram[value];
				if (seen * 2 >= count) {
					return value;
				}
			}
			return 0;
		}
	}

	private record Rect(int x, int y, int width, int height) {

		long area() {
			return (long) width * height;
		}

		Rect shrink(Map<Side, Integer> insets) {
			var top = insets.getOrDefault(Side.TOP, 0);
			var bottom = insets.getOrDefault(Side.BOTTOM, 0);
			var left = insets.getOrDefault(Side.LEFT, 0);
			var right = insets.getOrDefault(Side.RIGHT, 0);
			return new Rect(x + left, y + top, Math.max(0, width - left - right), Math.max(0, height - top - bottom));
		}

		/**
		 * The largest centred rectangle inside this one with the aspect ratio {@code ratioWidth:ratioHeight}.
		 */
		Rect withAspectOf(int ratioWidth, int ratioHeight) {
			var ratio = (double) ratioWidth / ratioHeight;
			if ((double) width / Math.max(1, height) > ratio) {
				var newWidth = (int) Math.round(height * ratio);
				return new Rect(x + (width - newWidth) / 2, y, newWidth, height);
			}
			var newHeight = (int) Math.round(width / ratio);
			return new Rect(x, y + (height - newHeight) / 2, width, newHeight);
		}
	}

	private enum Side {
		TOP, RIGHT, BOTTOM, LEFT;

		private final String label = name().toLowerCase(Locale.ROOT);

		/**
		 * How many rows (top, bottom) or columns (left, right) the side can be peeled by.
		 */
		int depth(Rect rect) {
			return this == TOP || this == BOTTOM ? rect.height() : rect.width();
		}

		/**
		 * Statistics of the row or column {@code index} lines in from this side of {@code rect}.
		 */
		LineStats stats(BufferedImage image, Rect rect, int index) {
			return switch (this) {
				case TOP -> LineStats.of(image.getRGB(rect.x(), rect.y() + index, rect.width(), 1, null, 0,
						rect.width()));
				case BOTTOM -> LineStats.of(image.getRGB(rect.x(), rect.y() + rect.height() - 1 - index, rect.width(),
						1, null, 0, rect.width()));
				case LEFT -> LineStats.of(image.getRGB(rect.x() + index, rect.y(), 1, rect.height(), null, 0, 1));
				case RIGHT -> LineStats.of(image.getRGB(rect.x() + rect.width() - 1 - index, rect.y(), 1,
						rect.height(), null, 0, 1));
			};
		}
	}
}
