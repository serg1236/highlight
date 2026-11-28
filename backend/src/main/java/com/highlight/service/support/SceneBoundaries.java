package com.highlight.service.support;

import com.highlight.entity.BookScene;

import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * The sorted end offsets of a book's scenes. A temporary observation lasts until the end of the scene it is stated
 * in.
 */
public record SceneBoundaries(List<Integer> sceneEnds) {

	public static final SceneBoundaries NONE = new SceneBoundaries(List.of());

	/**
	 * Scenes without an end offset are skipped.
	 */
	public SceneBoundaries {
		sceneEnds = sceneEnds.stream().filter(Objects::nonNull).sorted().distinct().toList();
	}

	public static SceneBoundaries of(List<BookScene> scenes) {
		return new SceneBoundaries(scenes.stream().map(BookScene::getEndOffset).toList());
	}

	/**
	 * The first scene end after {@code offset}: the end of the scene containing it, or of the next scene when it lies
	 * between scenes. {@link Integer#MAX_VALUE} when no scene ends after it, so a state stated there never expires.
	 */
	public int endAfter(int offset) {
		var index = Collections.binarySearch(sceneEnds, offset + 1);
		var insertion = index >= 0 ? index : -index - 1;
		return insertion < sceneEnds.size() ? sceneEnds.get(insertion) : Integer.MAX_VALUE;
	}
}
