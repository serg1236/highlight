package com.highlight.service.support;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BookChunkTest {

	private static final BookChunk CHUNK = new BookChunk(2, 0, 100, List.of(
			new ChunkSegment(0, "One", 0, 10, false),
			new ChunkSegment(1, "Two", 12, 50, false),
			new ChunkSegment(2, "Three", 52, 80, false),
			new ChunkSegment(3, "Four", 82, 100, false)));

	@Test
	void slice_insideSegments_clipsThemAndMarksContinuation() {
		// given
		var expected = new BookChunk(2, 20, 60, List.of(
				new ChunkSegment(1, "Two", 20, 50, true),
				new ChunkSegment(2, "Three", 52, 60, false)));

		// when
		var actual = CHUNK.slice(20, 60);

		// then
		assertEquals(expected, actual);
	}

	@Test
	void slice_onSegmentBoundaries_excludesNeighboursAndIsNoContinuation() {
		// given
		var expected = new BookChunk(2, 12, 50, List.of(new ChunkSegment(1, "Two", 12, 50, false)));

		// when
		var actual = CHUNK.slice(12, 50);

		// then
		assertEquals(expected, actual);
	}
}
