package com.highlight.service.support;

import com.highlight.entity.BookScene;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SceneBoundariesTest {

	private static final SceneBoundaries SCENES = new SceneBoundaries(Arrays.asList(80, null, 40, 120, 40));

	@Test
	void sceneEnds_sortedWithoutNullsAndDuplicates() {
		assertEquals(List.of(40, 80, 120), SCENES.sceneEnds());
	}

	@ParameterizedTest(name = "offset {0} -> {1}")
	@CsvSource({"0, 40", "39, 40", "40, 80", "79, 80", "119, 120", "120, " + Integer.MAX_VALUE,
			"500, " + Integer.MAX_VALUE})
	void endAfter_firstSceneEndAfterOffset(int offset, int expected) {
		assertEquals(expected, SCENES.endAfter(offset));
	}

	@Test
	void endAfter_noScenes_neverEnds() {
		assertEquals(Integer.MAX_VALUE, SceneBoundaries.NONE.endAfter(10));
	}

	@Test
	void of_usesSceneEndOffsets() {
		var scenes = List.of(BookScene.builder().startOffset(0).endOffset(50).build(),
				BookScene.builder().startOffset(50).build());

		assertEquals(new SceneBoundaries(List.of(50)), SceneBoundaries.of(scenes));
	}
}
