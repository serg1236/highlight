package com.highlight.service.support;

import com.highlight.ai.ExtractedScene;

import java.util.Optional;

/**
 * A reported scene with its place in the book text.
 *
 * @param start    where its start quote is; empty when the quote cannot be found
 * @param end      where the scene ends, never past the next located start
 * @param endFound whether the end quote was found; otherwise {@code end} is the next located start or the chunk end
 */
public record LocatedScene(ExtractedScene scene, Optional<TextSpan> start, int end, boolean endFound) {
}
