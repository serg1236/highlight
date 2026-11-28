package com.highlight.service.support;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Finds a model-reported quote in the book text. Offsets always come from here, never from the model.
 * {@link #locate} matches exactly first, then tolerant of case, whitespace, quote marks and dashes.
 * {@link #locateApproximately} is a further fallback for quotes the model altered slightly.
 */
@Component
public class QuoteLocator {

	private static final int MIN_QUOTE_LENGTH = 3;

	private static final String TRIM_CHARS = "\"'“”‘’«»„….";

	private static final int MIN_APPROXIMATE_WORDS = 3;

	private static final int MIN_PREFIX_MATCH_LENGTH = 4;

	private static final int MIN_SHARED_PREFIX = 3;

	private static final int ENDING_TOLERANCE = 2;

	public Optional<TextSpan> locate(String text, int from, int to, String quote) {
		var cleaned = trimQuote(quote);
		if (cleaned.length() < MIN_QUOTE_LENGTH) {
			return Optional.empty();
		}
		var exact = text.indexOf(cleaned, from);
		if (exact >= 0 && exact + cleaned.length() <= to) {
			return Optional.of(new TextSpan(exact, exact + cleaned.length()));
		}
		return locateNormalized(text, from, to, cleaned);
	}

	/**
	 * Finds the passage a slightly altered quote came from: the longest run of consecutive words shared by the quote
	 * and the region, where two words also match when only their endings differ (such as a name in another
	 * grammatical case). Punctuation and "..." are ignored. The run must have at least three words and cover at
	 * least half of the quote's words; the first such run in the region wins a tie. Call it only after
	 * {@link #locate} found nothing.
	 *
	 * @return the span from the first to the last word of the run
	 */
	public Optional<TextSpan> locateApproximately(String text, int from, int to, String quote) {
		var quoteWords = quote == null ? List.<Word>of() : words(quote, 0, quote.length());
		if (quoteWords.size() < MIN_APPROXIMATE_WORDS) {
			return Optional.empty();
		}
		var textWords = words(text, from, to);
		var previous = new int[quoteWords.size() + 1];
		var current = new int[quoteWords.size() + 1];
		var bestLength = 0;
		var bestEnd = -1;
		for (var t = 0; t < textWords.size(); t++) {
			var textWord = textWords.get(t).value();
			for (var q = 0; q < quoteWords.size(); q++) {
				current[q + 1] = sameWord(textWord, quoteWords.get(q).value()) ? previous[q] + 1 : 0;
				if (current[q + 1] > bestLength) {
					bestLength = current[q + 1];
					bestEnd = t;
				}
			}
			var swap = previous;
			previous = current;
			current = swap;
		}
		if (bestLength < MIN_APPROXIMATE_WORDS || bestLength * 2 < quoteWords.size()) {
			return Optional.empty();
		}
		return Optional.of(new TextSpan(textWords.get(bestEnd - bestLength + 1).start(), textWords.get(bestEnd).end()));
	}

	/**
	 * Equal words, or words of at least four characters that differ only in their last two characters.
	 */
	private static boolean sameWord(String first, String second) {
		if (first.equals(second)) {
			return true;
		}
		var shorter = Math.min(first.length(), second.length());
		if (shorter < MIN_PREFIX_MATCH_LENGTH) {
			return false;
		}
		var shared = 0;
		while (shared < shorter && first.charAt(shared) == second.charAt(shared)) {
			shared++;
		}
		return shared >= Math.max(MIN_SHARED_PREFIX, shorter - ENDING_TOLERANCE);
	}

	/**
	 * Lower-cased runs of letters and digits in {@code [from, to)}; an apostrophe between letters stays in the word.
	 */
	private static List<Word> words(String source, int from, int to) {
		var words = new ArrayList<Word>();
		var value = new StringBuilder();
		var start = from;
		for (var i = from; i < to; i++) {
			var c = normalizeChar(source.charAt(i));
			var apostropheInWord = c == '\'' && !value.isEmpty() && i + 1 < to
								   && isWordChar(source.charAt(i + 1));
			if (isWordChar(c) || apostropheInWord) {
				if (value.isEmpty()) {
					start = i;
				}
				value.append(c);
			} else if (!value.isEmpty()) {
				words.add(new Word(value.toString(), start, i));
				value.setLength(0);
			}
		}
		if (!value.isEmpty()) {
			words.add(new Word(value.toString(), start, to));
		}
		return words;
	}

	private static boolean isWordChar(char c) {
		return Character.isLetterOrDigit(c) || Character.getType(c) == Character.NON_SPACING_MARK;
	}

	private record Word(String value, int start, int end) {
	}

	private static Optional<TextSpan> locateNormalized(String text, int from, int to, String quote) {
		var region = new StringBuilder();
		var originalIndex = new ArrayList<Integer>();
		for (var i = from; i < to; i++) {
			var c = normalizeChar(text.charAt(i));
			if (c == ' ' && (region.isEmpty() || region.charAt(region.length() - 1) == ' ')) {
				continue;
			}
			region.append(c);
			originalIndex.add(i);
		}
		var normalizedQuote = normalize(quote);
		var found = region.indexOf(normalizedQuote);
		if (found < 0) {
			return Optional.empty();
		}
		var start = originalIndex.get(found);
		var end = originalIndex.get(found + normalizedQuote.length() - 1) + 1;
		return Optional.of(new TextSpan(start, end));
	}

	private static String normalize(String value) {
		var result = new StringBuilder();
		for (var i = 0; i < value.length(); i++) {
			var c = normalizeChar(value.charAt(i));
			if (c == ' ' && (result.isEmpty() || result.charAt(result.length() - 1) == ' ')) {
				continue;
			}
			result.append(c);
		}
		return result.toString().strip();
	}

	private static char normalizeChar(char c) {
		if (Character.isWhitespace(c) || Character.isSpaceChar(c)) {
			return ' ';
		}
		return switch (c) {
			case '‘', '’', 'ʼ', '`' -> '\'';
			case '“', '”', '«', '»', '„' -> '"';
			case '–', '—', '‑', '‒' -> '-';
			default -> Character.toLowerCase(c);
		};
	}

	private static String trimQuote(String quote) {
		if (quote == null) {
			return "";
		}
		var start = 0;
		var end = quote.length();
		while (start < end && isTrimmable(quote.charAt(start))) {
			start++;
		}
		while (end > start && isTrimmable(quote.charAt(end - 1))) {
			end--;
		}
		return quote.substring(start, end);
	}

	private static boolean isTrimmable(char c) {
		return Character.isWhitespace(c) || TRIM_CHARS.indexOf(c) >= 0;
	}
}
