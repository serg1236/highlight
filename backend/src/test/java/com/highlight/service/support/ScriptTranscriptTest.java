package com.highlight.service.support;

import com.highlight.ai.ComicScript;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ScriptTranscriptTest {

	private final ScriptTranscript transcript = new ScriptTranscript(new QuoteLocator());

	@Test
	void render_linesFarApart_shouldNoteTheSkippedText() {
		// given
		var skipped = "x".repeat(1498);
		var scene = "— Де ви її взяли? " + skipped + " — Погляньте: сніг не прибирали тиждень";
		var script = script(
				panel("[A] stares at the folder", List.of(line("Тупогуб", "Де ви її взяли?"))),
				panel("[A] points at the window", List.of(line("Тупогуб", "Погляньте: сніг не прибирали тиждень"))));
		var expected = """
				Panel 1
				Picture: Тупогуб stares at the folder Тупогуб: stands still.
				Тупогуб: Де ви її взяли?

				Panel 2
				Picture: Тупогуб points at the window Тупогуб: stands still.
				Тупогуб: Погляньте: сніг не прибирали тиждень
				(1,502 characters of the scene lie between this line and the one before it)""";

		// when
		var actual = transcript.render(script, scene);

		// then
		assertEquals(expected, actual);
	}

	@Test
	void render_adjacentLines_noNotes() {
		// given
		var scene = "\"Have you found it?\" he asked. \"No, sir, we have not.\"";
		var script = script(panel("[A] asks", List.of(line("Holmes", "Have you found it?"),
				line("Wiggins", "No, sir, we have not."))));
		var expected = """
				Panel 1
				Picture: Тупогуб asks Тупогуб: stands still.
				Holmes: Have you found it?
				Wiggins: No, sir, we have not.""";

		// when
		var actual = transcript.render(script, scene);

		// then
		assertEquals(expected, actual);
	}

	@Test
	void render_lineBeforeThePreviousOne_shouldNoteTheOrder() {
		// given
		var scene = "\"Have you found it?\" he asked. \"No, sir, we have not.\"";
		var script = script(panel("[A] asks", List.of(line("Wiggins", "No, sir, we have not."),
				line("Holmes", "Have you found it?"))));
		var expected = """
				Panel 1
				Picture: Тупогуб asks Тупогуб: stands still.
				Wiggins: No, sir, we have not.
				Holmes: Have you found it?
				(comes earlier in the scene than the line before it)""";

		// when
		var actual = transcript.render(script, scene);

		// then
		assertEquals(expected, actual);
	}

	@Test
	void render_repeatedPhrase_takesTheOccurrenceAfterThePreviousLine() {
		// given
		var scene = "\"Come here.\" \"Why should I?\" \"Come here.\"";
		var script = script(panel("[A] beckons", List.of(line("Anna", "Why should I?"), line("Ben", "Come here."))));
		var expected = """
				Panel 1
				Picture: Тупогуб beckons Тупогуб: stands still.
				Anna: Why should I?
				Ben: Come here.""";

		// when
		var actual = transcript.render(script, scene);

		// then
		assertEquals(expected, actual);
	}

	@Test
	void render_slightlyAlteredLine_isLocatedApproximately() {
		// given
		var scene = "\"The hour itself,\" said Scrooge triumphantly, \"and nothing else at all!\"";
		var script = script(panel("[A] waits", List.of(line("Scrooge", "The hour itself, and nothing else at all!"))));
		var expected = """
				Panel 1
				Picture: Тупогуб waits Тупогуб: stands still.
				Scrooge: The hour itself, and nothing else at all!""";

		// when
		var actual = transcript.render(script, scene);

		// then
		assertEquals(expected, actual);
	}

	@Test
	void render_inventedAndIncompleteFields_shouldNoteTheInventedLineAndSkipBlanks() {
		// given
		var unnamed = new ComicScript.Figure(null, " ", "");
		var script = script(
				new ComicScript.Panel(null, null, 0, List.of(unnamed), "[A] waits", " two footmen ",
						List.of(line(" ", "Completely invented words"), line("Anna", " ")), "", null, "Narration."),
				new ComicScript.Panel(null, null, 0, null, null, null, null, "", null, null));
		var expected = """
				Panel 1
				Picture: someone waits Also: two footmen
				Unknown: Completely invented words
				(not found in the scene)

				Panel 2
				Picture:\s""";

		// when
		var actual = transcript.render(script, "A short scene.");

		// then
		assertEquals(expected, actual);
	}

	private static ComicScript script(ComicScript.Panel... panels) {
		return new ComicScript(List.of(), List.of(panels), List.of());
	}

	private static ComicScript.Panel panel(String composition, List<ComicScript.Line> dialog) {
		return new ComicScript.Panel(null, null, 0, List.of(new ComicScript.Figure("Тупогуб", "stands still", "")),
				composition, "", dialog, "", null, null);
	}

	private static ComicScript.Line line(String speaker, String quote) {
		return new ComicScript.Line(speaker, quote, "");
	}
}
