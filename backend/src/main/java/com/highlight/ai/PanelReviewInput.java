package com.highlight.ai;

import com.highlight.ai.ClaudeStructuredCaller.CaptionedImage;

import java.util.List;

/**
 * What a panel review judges: the drawn panel, the reference images it was drawn from, and what it must show.
 *
 * @param panel      the drawn panel, captioned as image 1
 * @param references the reference images, captioned with their numbers from 2 on
 */
public record PanelReviewInput(CaptionedImage panel, List<CaptionedImage> references, List<ChecklistItem> checklist) {

	/**
	 * @param id   a short id the review answers with, e.g. {@code person-A}
	 * @param text what the panel must show, in English
	 */
	public record ChecklistItem(String id, String text) {
	}
}
