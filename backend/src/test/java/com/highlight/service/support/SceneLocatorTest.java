package com.highlight.service.support;

import com.highlight.ai.ExtractedScene;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SceneLocatorTest {

	private static final String TEXT = "Anna met Ben at the old inn by the river. They talked for hours. "
									   + "Later, at home, Anna wrote a long letter to her sister. She sealed it.";

	private static final BookChunk CHUNK = new BookChunk(0, 0, TEXT.length(), List.of());

	private final SceneLocator locator = new SceneLocator(new QuoteLocator());

	@Test
	void locate_quotesFound() {
		// given
		var first = scene("Anna met Ben", "talked for hours");
		var second = scene("Later, at home", "She sealed it");
		var expected = List.of(
				new LocatedScene(first, span("Anna met Ben"), end("talked for hours"), true),
				new LocatedScene(second, span("Later, at home"), end("She sealed it"), true));

		// when
		var actual = locator.locate(TEXT, CHUNK, List.of(first, second));

		// then
		assertEquals(expected, actual);
	}

	@Test
	void locate_alteredQuotes_locatedApproximately() {
		// given
		var scene = scene("Suddenly Anna wrote a long letter to her", "letter to her sister gladly");
		var expected = List.of(new LocatedScene(scene, span("Anna wrote a long letter to her"),
				end("letter to her sister"), true));

		// when
		var actual = locator.locate(TEXT, CHUNK, List.of(scene));

		// then
		assertEquals(expected, actual);
	}

	@Test
	void locate_alteredStartQuoteOutsideItsNeighbours_notLocated() {
		// given: the words are in the text, but after the next scene's start
		var first = scene("Suddenly Anna wrote a long letter to her", "unknown words");
		var second = scene("Later, at home", "She sealed it");
		var expected = List.of(
				new LocatedScene(first, Optional.empty(), TEXT.indexOf("Later, at home"), false),
				new LocatedScene(second, span("Later, at home"), end("She sealed it"), true));

		// when
		var actual = locator.locate(TEXT, CHUNK, List.of(first, second));

		// then
		assertEquals(expected, actual);
	}

	@Test
	void locate_endQuoteMissingOrPastNextStart_endsAtNextStartOrChunkEnd() {
		// given
		var first = scene("Anna met Ben", "She sealed it");
		var second = scene("Later, at home", "unknown words");
		var expected = List.of(
				new LocatedScene(first, span("Anna met Ben"), TEXT.indexOf("Later, at home"), true),
				new LocatedScene(second, span("Later, at home"), TEXT.length(), false));

		// when
		var actual = locator.locate(TEXT, CHUNK, List.of(first, second));

		// then
		assertEquals(expected, actual);
	}

	private static ExtractedScene scene(String startQuote, String endQuote) {
		return new ExtractedScene(true, startQuote, endQuote, 1, false, "", false, List.of(), "", "", "", null, "",
				false, "");
	}

	private static Optional<TextSpan> span(String quote) {
		return Optional.of(new TextSpan(TEXT.indexOf(quote), end(quote)));
	}

	private static int end(String quote) {
		return TEXT.indexOf(quote) + quote.length();
	}
}
