package com.highlight.service.support;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

class QuoteLocatorTest {

	private static final String TEXT = "She had “long, dark   hair” and wore a red—scarlet cloak.\n\nHe was tall.";

	private static final String UKRAINIAN_TEXT = """
			Я прийшов на зустріч зі своїм новим тренером з усвідомленості. Там я зустрів Клару Кернет, яка \
			працювала стажеркою. — Ти ж знаєш, я — лише адвокат. Він сидів у кутку. У своєму дизайнерському \
			костюмі здавався розгубленим. Від його ідеального метра дев’яноста п’яти віяло силою.""";

	private final QuoteLocator locator = new QuoteLocator();

	static Stream<Arguments> locatableQuotes() {
		var cloak = TEXT.indexOf("red—scarlet cloak");
		var hair = TEXT.indexOf("long, dark");
		var tall = TEXT.indexOf("He was tall");
		return Stream.of(
				Arguments.of("exact match", "red—scarlet cloak", new TextSpan(cloak, cloak + 17)),
				Arguments.of("straight quotes and collapsed spaces", "\"long, dark hair\"",
						new TextSpan(hair, TEXT.indexOf("hair") + 4)),
				Arguments.of("case and dash differences", "RED-SCARLET CLOAK.", new TextSpan(cloak, cloak + 17)),
				Arguments.of("ellipsis around quote", "…He was tall…", new TextSpan(tall, tall + 11)),
				Arguments.of("quote spanning a paragraph break", "cloak. He was",
						new TextSpan(TEXT.indexOf("cloak"), tall + 6)));
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("locatableQuotes")
	void locate_found(String useCase, String quote, TextSpan expected) {
		assertEquals(Optional.of(expected), locator.locate(TEXT, 0, TEXT.length(), quote));
	}

	@Test
	void locate_absentQuote_empty() {
		assertEquals(Optional.empty(), locator.locate(TEXT, 0, TEXT.length(), "blue eyes"));
	}

	@Test
	void locate_quoteOutsideRegion_empty() {
		assertEquals(Optional.empty(), locator.locate(TEXT, 0, 20, "He was tall"));
	}

	@Test
	void locate_quoteBeforeRegion_empty() {
		assertEquals(Optional.empty(), locator.locate(TEXT, 30, TEXT.length(), "She had"));
	}

	@Test
	void locate_tooShortQuote_empty() {
		assertEquals(Optional.empty(), locator.locate(TEXT, 0, TEXT.length(), "\"He\""));
	}

	@Test
	void locate_nullQuote_empty() {
		assertEquals(Optional.empty(), locator.locate(TEXT, 0, TEXT.length(), null));
	}

	static Stream<Arguments> approximateQuotes() {
		return Stream.of(
				Arguments.of("name in another case", "Клара Кернет, яка працювала стажеркою",
						"Клару Кернет, яка працювала стажеркою"),
				Arguments.of("dropped particle", "Ти знаєш, я — лише адвокат.", "знаєш, я — лише адвокат"),
				Arguments.of("fragments joined with an ellipsis",
						"Він ... у своєму дизайнерському костюмі здавався розгубленим",
						"У своєму дизайнерському костюмі здавався розгубленим"),
				Arguments.of("rewritten opening", "Тож ми з новим тренером з усвідомленості",
						"новим тренером з усвідомленості"),
				Arguments.of("apostrophe variant inside a word", "метра дев'яносто п'яти",
						"метра дев’яноста п’яти"));
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("approximateQuotes")
	void locateApproximately_found(String useCase, String quote, String expectedPassage) {
		var start = UKRAINIAN_TEXT.indexOf(expectedPassage);

		assertEquals(Optional.of(new TextSpan(start, start + expectedPassage.length())),
				locator.locateApproximately(UKRAINIAN_TEXT, 0, UKRAINIAN_TEXT.length(), quote));
	}

	static Stream<Arguments> unmatchedApproximateQuotes() {
		return Stream.of(
				Arguments.of("made-up sentence", "Вона бачила в ньому справжнього героя"),
				Arguments.of("shared run shorter than half the quote",
						"Я прийшов на нараду з паном директором та його заступником у понеділок"),
				Arguments.of("fewer than three words", "Клара Кернет"),
				Arguments.of("only ellipsis", "..."));
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("unmatchedApproximateQuotes")
	void locateApproximately_notFound(String useCase, String quote) {
		assertEquals(Optional.empty(), locator.locateApproximately(UKRAINIAN_TEXT, 0, UKRAINIAN_TEXT.length(), quote));
	}

	@Test
	void locateApproximately_passageOutsideRegion_empty() {
		var regionEnd = UKRAINIAN_TEXT.indexOf("Клару");

		assertEquals(Optional.empty(), locator.locateApproximately(UKRAINIAN_TEXT, 0, regionEnd,
				"Клара Кернет, яка працювала стажеркою"));
	}

	@Test
	void locateApproximately_nullQuote_empty() {
		assertEquals(Optional.empty(), locator.locateApproximately(UKRAINIAN_TEXT, 0, UKRAINIAN_TEXT.length(), null));
	}
}
