/*
 * Converts the reader's lettering between its on-screen shape and the shape the server stores per panel image.
 */
import type { Panel, PanelImage, SavedBubble, SavedCaption } from '../api/types';
import type { Bubble } from './bubbleModel';
import type { CaptionLine } from './exportComic';

const speakerOf = (panel: Panel, lineIndex: number) =>
	panel.lines.find((l) => l.lineIndex === lineIndex)?.speakerName ?? null;

export const toSavedBubble = (b: Bubble): SavedBubble => ({
	lineIndex: b.lineIndex,
	text: b.text,
	x: b.x,
	y: b.y,
	width: b.w,
	height: b.h ?? null,
	tailX: b.tail.x,
	tailY: b.tail.y,
	seed: b.seed,
});

export const toSavedCaption = (c: CaptionLine): SavedCaption => ({ lineIndex: c.lineIndex, text: c.text });

/** The image's saved bubbles in the on-screen shape; undefined when the reader never edited them. */
export function savedBubbles(image: PanelImage, panel: Panel, idPrefix: string): Bubble[] | undefined {
	return image.bubbles?.map((s) => ({
		id: `${idPrefix}-${s.lineIndex}`,
		lineIndex: s.lineIndex,
		speaker: speakerOf(panel, s.lineIndex),
		text: s.text,
		x: s.x,
		y: s.y,
		w: s.width,
		...(s.height == null ? {} : { h: s.height }),
		tail: { x: s.tailX, y: s.tailY },
		seed: s.seed,
	}));
}

/** The image's saved caption lines; undefined when the reader never edited them. */
export function savedCaptions(image: PanelImage, panel: Panel): CaptionLine[] | undefined {
	return image.captions?.map((s) => ({ lineIndex: s.lineIndex, speaker: speakerOf(panel, s.lineIndex), text: s.text }));
}
