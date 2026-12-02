package com.highlight.service.support;

import com.highlight.ai.ExtractedScene;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Locates the scenes reported for a chunk in the book text, by their start and end quotes and in reading order. A
 * quote that {@link QuoteLocator#locate} cannot find is looked for with {@link QuoteLocator#locateApproximately},
 * start quotes only between the neighbouring scenes located so far.
 */
@Component
@RequiredArgsConstructor
public class SceneLocator {

	private final QuoteLocator quoteLocator;

	public List<LocatedScene> locate(String text, BookChunk chunk, List<ExtractedScene> scenes) {
		var starts = locateStarts(text, chunk, scenes);
		var located = new ArrayList<LocatedScene>();
		var searchFrom = chunk.startOffset();
		for (var i = 0; i < scenes.size(); i++) {
			var start = starts.get(i);
			searchFrom = start.map(TextSpan::start).orElse(searchFrom);
			var limit = nextStart(starts, i).orElse(chunk.endOffset());
			var endQuote = scenes.get(i).endQuote();
			var end = quoteLocator.locate(text, searchFrom, chunk.endOffset(), endQuote);
			if (end.isEmpty()) {
				end = quoteLocator.locateApproximately(text, searchFrom, limit, endQuote);
			}
			located.add(new LocatedScene(scenes.get(i), start,
					end.map(span -> Math.min(span.end(), limit)).orElse(limit), end.isPresent()));
		}
		return located;
	}

	private List<Optional<TextSpan>> locateStarts(String text, BookChunk chunk, List<ExtractedScene> scenes) {
		var starts = new ArrayList<Optional<TextSpan>>();
		var cursor = chunk.startOffset();
		for (var scene : scenes) {
			var span = quoteLocator.locate(text, cursor, chunk.endOffset(), scene.startQuote());
			cursor = span.map(TextSpan::end).orElse(cursor);
			starts.add(span);
		}
		cursor = chunk.startOffset();
		for (var i = 0; i < scenes.size(); i++) {
			if (starts.get(i).isEmpty()) {
				var limit = nextStart(starts, i).orElse(chunk.endOffset());
				starts.set(i, quoteLocator.locateApproximately(text, cursor, limit, scenes.get(i).startQuote()));
			}
			cursor = starts.get(i).map(TextSpan::end).orElse(cursor);
		}
		return starts;
	}

	private static Optional<Integer> nextStart(List<Optional<TextSpan>> starts, int index) {
		return starts.stream()
				.skip(index + 1L)
				.flatMap(Optional::stream)
				.map(TextSpan::start)
				.findFirst();
	}
}
