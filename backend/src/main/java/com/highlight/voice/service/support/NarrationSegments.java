package com.highlight.voice.service.support;

import com.highlight.entity.ComicPanel;
import com.highlight.entity.ComicPanelImage;
import com.highlight.entity.ComicPanelLine;
import com.highlight.entity.LetteringItem;
import com.highlight.voice.dto.SegmentKind;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Builds the spoken segments of a comic in playback order: per panel, its narration first, then its dialog lines.
 * A line says what its bubble or caption on the panel's current image says, which the reader may have edited; a
 * line the reader emptied is not spoken.
 */
public final class NarrationSegments {

	public static final String NARRATOR = "Narrator";

	private NarrationSegments() {
	}

	/**
	 * @param panels        panels in reading order
	 * @param lines         dialog lines per panel id
	 * @param currentImages the image each panel shows (its highest READY version), per panel id
	 */
	public static List<Segment> build(List<ComicPanel> panels, Map<Long, List<ComicPanelLine>> lines,
									  Map<Long, ComicPanelImage> currentImages) {
		var segments = new ArrayList<Segment>();
		for (var panel : panels) {
			if (!isBlank(panel.getNarration())) {
				segments.add(new Segment(panel.getId(), panel.getPanelIndex(), null, SegmentKind.NARRATION, null,
						NARRATOR, panel.getNarration().strip(), null));
			}
			var lettered = letteredTexts(currentImages.get(panel.getId()));
			for (var line : lines.getOrDefault(panel.getId(), List.of())) {
				var text = lettered.getOrDefault(line.getLineIndex(), line.getText());
				if (isBlank(text)) {
					continue;
				}
				segments.add(new Segment(panel.getId(), panel.getPanelIndex(), line.getLineIndex(), SegmentKind.DIALOG,
						line.getSpeakerCharacterId(), line.getSpeakerName(), text.strip(), line.getDelivery()));
			}
		}
		return segments;
	}

	/**
	 * Hex SHA-256 of everything that makes a clip sound the way it does.
	 */
	public static String hash(String voiceId, String model, String delivery, String text) {
		var input = String.join("\n", voiceId, model, delivery == null ? "" : delivery.strip(), text);
		try {
			var digest = MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest);
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("SHA-256 is not available", e);
		}
	}

	/**
	 * Storage name of a segment's clip: {@code comic_<comicId>_p<panelIndex>_n} for narration,
	 * {@code comic_<comicId>_p<panelIndex>_l<lineIndex>} for a dialog line.
	 */
	public static String baseName(Long comicId, int panelIndex, Integer lineIndex) {
		return "comic_" + comicId + "_p" + panelIndex + (lineIndex == null ? "_n" : "_l" + lineIndex);
	}

	private static Map<Integer, String> letteredTexts(ComicPanelImage image) {
		return Optional.ofNullable(image)
				.map(ComicPanelImage::getLettering)
				.orElse(List.of())
				.stream()
				.filter(item -> item.text() != null)
				.collect(Collectors.toMap(LetteringItem::lineIndex, LetteringItem::text, (first, second) -> first));
	}

	private static boolean isBlank(String value) {
		return value == null || value.isBlank();
	}

	/**
	 * @param lineIndex          null for the panel's narration
	 * @param speakerCharacterId null for the narrator and for speakers outside the character catalogue
	 * @param delivery           English directions for how the line is said; null when neutral
	 */
	public record Segment(Long panelId, int panelIndex, Integer lineIndex, SegmentKind kind, Long speakerCharacterId,
						  String speakerName, String text, String delivery) {

		/**
		 * Identifies the segment's clip within a comic.
		 */
		public SegmentKey key() {
			return new SegmentKey(panelId, lineIndex);
		}
	}

	/**
	 * A panel and its dialog line, or null for its narration.
	 */
	public record SegmentKey(Long panelId, Integer lineIndex) {
	}
}
