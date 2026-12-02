import { describe, expect, it } from 'vitest';
import type { PanelLine } from '../api/types';
import { aimTail, bubbleBox, initialBubbles, MAX_WIDTH, moveBubble, resizeBubble, type Frame } from './bubbleModel';

const frame: Frame = { width: 400, height: 300, fontPx: 16, measure: (s) => s.length * 8 };

const line = (lineIndex: number, text: string): PanelLine => ({
	lineIndex, text, speakerCharacterId: null, speakerName: `Speaker ${lineIndex}`, startOffset: null, endOffset: null, delivery: null,
});

describe('initialBubbles', () => {
	const area = { x: 0.05, y: 0.04, width: 0.5, height: 0.4 };

	it('makes one bubble per line, in speaking order, starting at the area', () => {
		const bubbles = initialBubbles([line(1, 'Second'), line(0, 'First')], area, frame, 'img-1');
		expect(bubbles.map((b) => b.text)).toEqual(['First', 'Second']);
		expect(bubbles[0]).toMatchObject({ id: 'img-1-0', speaker: 'Speaker 0', x: 0.05, y: 0.04, w: 0.5 });
	});

	it('stacks bubbles downward without overlapping', () => {
		const [a, b] = initialBubbles([line(0, 'Come, Darcy, I must have you dance.'), line(1, 'I certainly shall not.')], area, frame, 'k');
		const boxA = bubbleBox(a, frame).body;
		const boxB = bubbleBox(b, frame).body;
		expect(boxB.y).toBeGreaterThan(boxA.y + boxA.h);
	});

	it('puts the second bubble on the right side of the area', () => {
		const [, b] = initialBubbles([line(0, 'Hello'), line(1, 'Hi')], area, frame, 'k');
		const box = bubbleBox(b, frame).body;
		expect(box.x + box.w).toBeCloseTo((area.x + area.width) * frame.width, 5);
	});

	it('points the tail below the body', () => {
		const [a] = initialBubbles([line(0, 'Hello')], area, frame, 'k');
		const box = bubbleBox(a, frame);
		expect(box.tip.y).toBeGreaterThan(box.body.y + box.body.h);
	});

	it('limits the width to 62% of the panel even for a wide area', () => {
		const [a] = initialBubbles([line(0, 'Hello')], { x: 0, y: 0, width: 1, height: 0.3 }, frame, 'k');
		expect(a.w).toBe(MAX_WIDTH);
	});

	it('keeps a bubble inside the panel when the area is at the bottom edge', () => {
		const [a] = initialBubbles([line(0, 'Hello there')], { x: 0.8, y: 0.98, width: 0.2, height: 0.02 }, frame, 'k');
		const box = bubbleBox(a, frame).body;
		expect(box.x + box.w).toBeLessThanOrEqual(frame.width + 1e-9);
		expect(box.y + box.h).toBeLessThanOrEqual(frame.height + 1e-9);
	});
});

describe('moveBubble', () => {
	const [bubble] = initialBubbles([line(0, 'Hello')], { x: 0.25, y: 0.25, width: 0.5, height: 0.5 }, frame, 'k');

	it('moves body and tail together', () => {
		const moved = moveBubble(bubble, 40, 30, frame);
		expect(moved.x).toBeCloseTo(bubble.x + 0.1, 9);
		expect(moved.y).toBeCloseTo(bubble.y + 0.1, 9);
		expect(moved.tail.x).toBeCloseTo(bubble.tail.x + 0.1, 9);
		expect(moved.tail.y).toBeCloseTo(bubble.tail.y + 0.1, 9);
	});

	it('stops at the panel edge', () => {
		const moved = moveBubble(bubble, -10_000, 10_000, frame);
		const box = bubbleBox(moved, frame).body;
		expect(moved.x).toBe(0);
		expect(box.y + box.h).toBeCloseTo(frame.height, 6);
	});
});

describe('aimTail', () => {
	it('keeps the tip inside the image', () => {
		const [bubble] = initialBubbles([line(0, 'Hello')], { x: 0, y: 0, width: 0.5, height: 0.5 }, frame, 'k');
		expect(aimTail(bubble, { x: 1.4, y: -0.2 }).tail).toEqual({ x: 1, y: 0 });
	});
});

describe('resizeBubble', () => {
	const [bubble] = initialBubbles([line(0, 'Come, Darcy, I must have you dance.')], { x: 0.1, y: 0.1, width: 0.5, height: 0.4 }, frame, 'k');
	const before = bubbleBox(bubble, frame);
	const textMiddle = (box: ReturnType<typeof bubbleBox>) => box.body.y + box.padY + (box.lines.length * box.lineHeightPx) / 2;

	it('grows the body and keeps its top-left corner and the tail tip', () => {
		const resized = resizeBubble(bubble, 40, 30, frame);
		const box = bubbleBox(resized, frame);
		expect(box.body.w).toBeCloseTo(before.body.w + 40, 6);
		expect(box.body.h).toBeCloseTo(before.body.h + 30, 6);
		expect(box.body.x).toBe(before.body.x);
		expect(box.body.y).toBe(before.body.y);
		expect(resized.tail).toEqual(bubble.tail);
	});

	it('keeps the text centred in a taller body', () => {
		const box = bubbleBox(resizeBubble(bubble, 0, 60, frame), frame);
		expect(box.body.h).toBeCloseTo(before.body.h + 60, 6);
		expect(textMiddle(box)).toBeCloseTo(box.body.y + box.body.h / 2, 6);
	});

	it('does not re-wrap the text when only the height changes', () => {
		expect(bubbleBox(resizeBubble(bubble, 0, 20, frame), frame).lines).toEqual(before.lines);
	});

	it('re-wraps into fewer lines when widened', () => {
		const box = bubbleBox(resizeBubble(bubble, 400, 0, frame), frame);
		expect(box.lines.length).toBeLessThan(before.lines.length);
	});

	it('never gets narrower than the longest word or lower than the text', () => {
		const box = bubbleBox(resizeBubble(bubble, -10_000, -10_000, frame), frame);
		expect(box.lines.join(' ')).toBe(bubble.text);
		expect(box.body.w).toBeCloseTo('Darcy,'.length * 8 + 2 * box.padX, 1);
		expect(box.body.h).toBeCloseTo(box.lines.length * box.lineHeightPx + 2 * before.padY, 6);
	});

	it('stops at the panel edge', () => {
		const box = bubbleBox(resizeBubble(bubble, 10_000, 10_000, frame), frame).body;
		expect(box.x + box.w).toBeCloseTo(frame.width, 1);
		expect(box.y + box.h).toBeCloseTo(frame.height, 6);
	});

	it('moves the body up when narrower text no longer fits below it', () => {
		const low = moveBubble(bubble, 0, 10_000, frame);
		const box = bubbleBox(resizeBubble(low, -10_000, 0, frame), frame).body;
		expect(box.y).toBeLessThan(bubbleBox(low, frame).body.y);
		expect(box.y + box.h).toBeCloseTo(frame.height, 6);
	});

	it('grows past the chosen height when the text gets longer', () => {
		const resized = resizeBubble(bubble, 0, 10, frame);
		const longer = { ...resized, text: `${bubble.text} ${bubble.text} ${bubble.text}` };
		const box = bubbleBox(longer, frame);
		expect(box.body.h).toBeGreaterThan(bubbleBox(resized, frame).body.h);
		expect(box.body.h).toBeCloseTo(box.lines.length * box.lineHeightPx + 2 * before.padY, 6);
	});

	it('keeps the chosen size when the text gets shorter', () => {
		const resized = resizeBubble(bubble, 20, 20, frame);
		const box = bubbleBox({ ...resized, text: 'No.' }, frame).body;
		expect(box.w).toBeCloseTo(before.body.w + 20, 6);
		expect(box.h).toBeCloseTo(before.body.h + 20, 6);
	});

	it('can still be moved to the panel edge', () => {
		const moved = moveBubble(resizeBubble(bubble, 40, 40, frame), 10_000, 10_000, frame);
		const box = bubbleBox(moved, frame).body;
		expect(box.x + box.w).toBeCloseTo(frame.width, 1);
		expect(box.y + box.h).toBeCloseTo(frame.height, 6);
	});
});
