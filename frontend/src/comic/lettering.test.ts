import { describe, expect, it } from 'vitest';
import type { Panel, PanelImage } from '../api/types';
import type { Bubble } from './bubbleModel';
import { savedBubbles, savedCaptions, toSavedBubble, toSavedCaption } from './lettering';

const panel = {
	lines: [
		{ lineIndex: 0, text: 'Tolerable.', speakerCharacterId: 5, speakerName: 'Darcy', startOffset: null, endOffset: null },
		{ lineIndex: 1, text: 'Not handsome.', speakerCharacterId: null, speakerName: null, startOffset: null, endOffset: null },
	],
} as unknown as Panel;

const image = (bubbles: PanelImage['bubbles'], captions: PanelImage['captions']) =>
	({ id: 7, bubbles, captions }) as unknown as PanelImage;

const resized: Bubble = {
	id: 'img-7-0', lineIndex: 0, speaker: 'Darcy', text: 'She is tolerable.', x: 0.1, y: 0.05, w: 0.4, h: 0.2,
	tail: { x: 0.3, y: 0.6 }, seed: 1.5,
};
const unsized: Bubble = {
	id: 'img-7-1', lineIndex: 1, speaker: null, text: 'Not handsome.', x: 0.5, y: 0.1, w: 0.3,
	tail: { x: 0.7, y: 0.4 }, seed: 2,
};

describe('bubbles', () => {
	it('round-trips through the saved shape, keeping an unset height unset', () => {
		const saved = [resized, unsized].map(toSavedBubble);

		expect(saved[1]).toEqual({ lineIndex: 1, text: 'Not handsome.', x: 0.5, y: 0.1, width: 0.3, height: null, tailX: 0.7, tailY: 0.4, seed: 2 });
		expect(savedBubbles(image(saved, null), panel, 'img-7')).toEqual([resized, unsized]);
	});

	it('is undefined when never saved', () => {
		expect(savedBubbles(image(null, null), panel, 'img-7')).toBeUndefined();
	});
});

describe('captions', () => {
	it('round-trips with the speaker taken from the panel line', () => {
		const lines = [{ lineIndex: 0, speaker: 'Darcy', text: 'Edited.' }, { lineIndex: 1, speaker: null, text: 'Also.' }];

		expect(savedCaptions(image(null, lines.map(toSavedCaption)), panel)).toEqual(lines);
	});

	it('is undefined when never saved', () => {
		expect(savedCaptions(image(null, null), panel)).toBeUndefined();
	});
});
