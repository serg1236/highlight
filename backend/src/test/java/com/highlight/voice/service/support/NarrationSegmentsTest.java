package com.highlight.voice.service.support;

import com.highlight.entity.ComicPanel;
import com.highlight.entity.ComicPanelImage;
import com.highlight.entity.ComicPanelLine;
import com.highlight.entity.LetteringItem;
import com.highlight.voice.dto.SegmentKind;
import com.highlight.voice.service.support.NarrationSegments.Segment;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class NarrationSegmentsTest {

	@Test
	void build_narrationFirstThenLinesWithLetteredText() {
		// given
		var first = ComicPanel.builder().id(10L).panelIndex(0).narration(" He looked at her. ").build();
		var second = ComicPanel.builder().id(11L).panelIndex(1).build();
		var lines = Map.of(
				10L, List.of(line(10L, 0, 5L, "Darcy", "She is tolerable.", "coldly"),
						line(10L, 1, null, "Footman", "Sir!", null)),
				11L, List.of(line(11L, 0, 6L, "Elizabeth", "Original.", null),
						line(11L, 1, 6L, "Elizabeth", "Emptied.", null)));
		var lettered = ComicPanelImage.builder().panelId(11L).lettering(List.of(
				LetteringItem.caption(0, "Edited by the reader."), LetteringItem.caption(1, "  "))).build();

		// when
		var actual = NarrationSegments.build(List.of(first, second), lines, Map.of(11L, lettered));

		// then
		assertEquals(List.of(
				new Segment(10L, 0, null, SegmentKind.NARRATION, null, "Narrator", "He looked at her.", null),
				new Segment(10L, 0, 0, SegmentKind.DIALOG, 5L, "Darcy", "She is tolerable.", "coldly"),
				new Segment(10L, 0, 1, SegmentKind.DIALOG, null, "Footman", "Sir!", null),
				new Segment(11L, 1, 0, SegmentKind.DIALOG, 6L, "Elizabeth", "Edited by the reader.", null)), actual);
	}

	@Test
	void build_silentPanel_hasNoSegments() {
		// when
		var actual = NarrationSegments.build(List.of(ComicPanel.builder().id(10L).narration(" ").build()), Map.of(),
				Map.of());

		// then
		assertEquals(List.of(), actual);
	}

	@Test
	void hash_changesWithEveryInput() {
		// given
		var base = NarrationSegments.hash("v", "m", "coldly", "Hi");

		// then
		assertEquals(64, base.length());
		assertEquals(base, NarrationSegments.hash("v", "m", " coldly ", "Hi"));
		assertEquals(NarrationSegments.hash("v", "m", null, "Hi"), NarrationSegments.hash("v", "m", "", "Hi"));
		assertNotEquals(base, NarrationSegments.hash("v2", "m", "coldly", "Hi"));
		assertNotEquals(base, NarrationSegments.hash("v", "m2", "coldly", "Hi"));
		assertNotEquals(base, NarrationSegments.hash("v", "m", "warmly", "Hi"));
		assertNotEquals(base, NarrationSegments.hash("v", "m", "coldly", "Hello"));
	}

	@Test
	void baseName() {
		assertEquals("comic_5_p2_n", NarrationSegments.baseName(5L, 2, null));
		assertEquals("comic_5_p2_l1", NarrationSegments.baseName(5L, 2, 1));
	}

	private static ComicPanelLine line(Long panelId, int lineIndex, Long speakerId, String speaker, String text,
									   String delivery) {
		return ComicPanelLine.builder().panelId(panelId).lineIndex(lineIndex).speakerCharacterId(speakerId)
				.speakerName(speaker).text(text).delivery(delivery).build();
	}
}
