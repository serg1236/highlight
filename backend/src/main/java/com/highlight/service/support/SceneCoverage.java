package com.highlight.service.support;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Finds the text of a chunk that no reported scene covers, so text the model skipped is noticed. Entries count as
 * follows:
 * <ul>
 * <li>A scene covers its text up to its end quote, or up to the next located scene when that quote is missing; the
 * last scene of the chunk then covers only its start quote.</li>
 * <li>A non-narrative entry without an end quote, or longer than {@value #MAX_NON_NARRATIVE_CHARS} characters, is not
 * trusted and also covers only its start quote.</li>
 * <li>An entry whose start quote was not found covers nothing, except a first scene that continues the previous
 * chunk: it covers the chunk from its start when its end quote was found.</li>
 * </ul>
 */
@Component
public class SceneCoverage {

	/**
	 * Shorter uncovered text, such as a chapter heading or a missed paragraph, is not worth another call.
	 */
	static final int MIN_GAP_CHARS = 2000;

	static final int MAX_NON_NARRATIVE_CHARS = 5000;

	/**
	 * Uncovered ranges of at least {@value #MIN_GAP_CHARS} characters, without surrounding whitespace and the punctuation
	 * that closes the text before them.
	 */
	public List<TextSpan> gaps(String text, BookChunk chunk, List<LocatedScene> scenes) {
		var gaps = new ArrayList<TextSpan>();
		var cursor = chunk.startOffset();
		for (var i = 0; i < scenes.size(); i++) {
			var covered = covered(chunk, scenes, i);
			if (covered == null) {
				continue;
			}
			addGap(gaps, text, chunk, cursor, covered.start());
			cursor = Math.max(cursor, covered.end());
		}
		addGap(gaps, text, chunk, cursor, chunk.endOffset());
		return gaps;
	}

	/**
	 * Whether the entry, the first of its chunk, covers the chunk from its start although its start quote was not found.
	 */
	public boolean isOpeningContinuation(LocatedScene located) {
		return located.start().isEmpty() && located.endFound() && located.scene().narrative()
			   && located.scene().continuesPrevious();
	}

	private TextSpan covered(BookChunk chunk, List<LocatedScene> scenes, int index) {
		var located = scenes.get(index);
		if (located.start().isEmpty()) {
			return index == 0 && isOpeningContinuation(located)
					? new TextSpan(chunk.startOffset(), located.end())
					: null;
		}
		var start = located.start().get();
		var whole = new TextSpan(start.start(), located.end());
		if (!located.scene().narrative()) {
			return located.endFound() && whole.end() - whole.start() <= MAX_NON_NARRATIVE_CHARS ? whole : start;
		}
		var followed = scenes.stream().skip(index + 1L).anyMatch(next -> next.start().isPresent());
		return located.endFound() || followed ? whole : start;
	}

	private static void addGap(List<TextSpan> gaps, String text, BookChunk chunk, int from, int to) {
		var start = from;
		var end = to;
		while (from > chunk.startOffset() && start < end && isClosingPunctuation(text.charAt(start))) {
			start++;
		}
		while (start < end && Character.isWhitespace(text.charAt(start))) {
			start++;
		}
		while (end > start && Character.isWhitespace(text.charAt(end - 1))) {
			end--;
		}
		if (end - start >= MIN_GAP_CHARS) {
			gaps.add(new TextSpan(start, end));
		}
	}

	/**
	 * Quotes are located without the punctuation around them, so a scene may end just before its full stop.
	 */
	private static boolean isClosingPunctuation(char c) {
		return !Character.isWhitespace(c) && !Character.isLetterOrDigit(c);
	}
}
