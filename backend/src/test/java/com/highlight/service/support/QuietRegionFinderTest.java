package com.highlight.service.support;

import com.highlight.service.support.QuietRegionFinder.Region;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

import static com.highlight.service.support.TestImages.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

class QuietRegionFinderTest {

	/**
	 * 20 x 20 pixels per grid cell.
	 */
	private static final int SIZE = 240;

	private static final Color WALL = new Color(150, 170, 150);

	private final QuietRegionFinder finder = new QuietRegionFinder();

	@Test
	void find_plainAreaInTopHalf_returnsIt() {
		// given
		var image = fill(noise(SIZE, SIZE), 0, 0, SIZE / 2, SIZE / 4, WALL);

		// when
		var actual = finder.find(png(image));

		// then
		assertEquals(Optional.of(new Region(0, 0, 0.5, 0.25)), actual);
	}

	@Test
	void find_plainAreaOnlyInBottomHalf_fallsBackToWholeImage() {
		// given
		var image = fill(noise(SIZE, SIZE), 0, SIZE * 2 / 3, SIZE, SIZE / 3, WALL);

		// when
		var actual = finder.find(png(image));

		// then
		assertEquals(Optional.of(new Region(0, 8.0 / 12, 1, 4.0 / 12)), actual);
	}

	@Test
	void find_detailEverywhere_isEmpty() {
		assertEquals(Optional.empty(), finder.find(png(noise(SIZE, SIZE))));
	}

	@Test
	void find_notAnImage_isEmpty() {
		assertEquals(Optional.empty(), finder.find("panel".getBytes(StandardCharsets.UTF_8)));
	}
}
