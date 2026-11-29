package com.highlight.service.support;

import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Optional;

/**
 * Finds where speech bubbles can go in a drawn panel: the largest low-detail rectangle, preferring the top half of the
 * image. The image is split into a {@link #GRID} x {@link #GRID} grid, and each cell's detail is the mean luminance
 * gradient of its pixels. A cell is quiet when its detail is at most {@link #QUIET_FACTOR} of the median cell's, plus
 * {@link #QUIET_FLOOR} so a flat image counts as quiet. A rectangle qualifies when all its cells are quiet and it covers
 * at least {@link #MIN_CELLS} cells.
 */
@Component
public class QuietRegionFinder {

	static final int GRID = 12;

	static final double QUIET_FACTOR = 0.6;

	static final double QUIET_FLOOR = 1.0;

	static final int MIN_CELLS = 6;

	/**
	 * A rectangle of the image as fractions of its width and height, from the top-left corner.
	 */
	public record Region(double x, double y, double width, double height) {
	}

	/**
	 * @return the region; empty when the bytes are no readable image or no rectangle is quiet enough
	 */
	public Optional<Region> find(byte[] bytes) {
		var image = read(bytes);
		if (image == null || image.getWidth() < GRID + 1 || image.getHeight() < GRID + 1) {
			return Optional.empty();
		}
		var quiet = quietCells(detail(image));
		return largest(quiet, GRID / 2).or(() -> largest(quiet, GRID));
	}

	/**
	 * Mean absolute luminance difference to the right and lower neighbour, per cell.
	 */
	private static double[][] detail(BufferedImage image) {
		var width = image.getWidth();
		var height = image.getHeight();
		var luminance = new int[width * height];
		var pixels = image.getRGB(0, 0, width, height, null, 0, width);
		for (var i = 0; i < pixels.length; i++) {
			var pixel = pixels[i];
			luminance[i] = (299 * ((pixel >> 16) & 0xFF) + 587 * ((pixel >> 8) & 0xFF) + 114 * (pixel & 0xFF)) / 1000;
		}
		var sums = new double[GRID][GRID];
		var counts = new int[GRID][GRID];
		for (var y = 0; y < height - 1; y++) {
			var row = y * GRID / height;
			for (var x = 0; x < width - 1; x++) {
				var here = luminance[y * width + x];
				var gradient = Math.abs(luminance[y * width + x + 1] - here)
							   + Math.abs(luminance[(y + 1) * width + x] - here);
				var column = x * GRID / width;
				sums[row][column] += gradient;
				counts[row][column]++;
			}
		}
		for (var row = 0; row < GRID; row++) {
			for (var column = 0; column < GRID; column++) {
				sums[row][column] = counts[row][column] == 0 ? 0 : sums[row][column] / counts[row][column];
			}
		}
		return sums;
	}

	private static boolean[][] quietCells(double[][] detail) {
		var sorted = Arrays.stream(detail).flatMapToDouble(Arrays::stream).sorted().toArray();
		var threshold = sorted[sorted.length / 2] * QUIET_FACTOR + QUIET_FLOOR;
		var quiet = new boolean[GRID][GRID];
		for (var row = 0; row < GRID; row++) {
			for (var column = 0; column < GRID; column++) {
				quiet[row][column] = detail[row][column] <= threshold;
			}
		}
		return quiet;
	}

	/**
	 * The largest all-quiet rectangle within the first {@code rows} rows; the higher one wins a tie.
	 */
	private static Optional<Region> largest(boolean[][] quiet, int rows) {
		var busy = new int[GRID + 1][GRID + 1];
		for (var row = 0; row < GRID; row++) {
			for (var column = 0; column < GRID; column++) {
				busy[row + 1][column + 1] = busy[row][column + 1] + busy[row + 1][column] - busy[row][column]
											+ (quiet[row][column] ? 0 : 1);
			}
		}
		int[] best = null;
		var bestArea = MIN_CELLS - 1;
		for (var top = 0; top < rows; top++) {
			for (var bottom = top; bottom < rows; bottom++) {
				for (var left = 0; left < GRID; left++) {
					for (var right = left; right < GRID; right++) {
						var area = (bottom - top + 1) * (right - left + 1);
						if (area > bestArea && busy[bottom + 1][right + 1] - busy[top][right + 1]
											   - busy[bottom + 1][left] + busy[top][left] == 0) {
							bestArea = area;
							best = new int[]{top, left, bottom, right};
						}
					}
				}
			}
		}
		if (best == null) {
			return Optional.empty();
		}
		return Optional.of(new Region((double) best[1] / GRID, (double) best[0] / GRID,
				(double) (best[3] - best[1] + 1) / GRID, (double) (best[2] - best[0] + 1) / GRID));
	}

	private static BufferedImage read(byte[] bytes) {
		try {
			return bytes == null ? null : ImageIO.read(new ByteArrayInputStream(bytes));
		} catch (IOException e) {
			return null;
		}
	}
}
