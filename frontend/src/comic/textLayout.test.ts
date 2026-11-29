import { describe, expect, it } from 'vitest';
import { bubbleFontPx, layoutText, LINE_HEIGHT, wrapText } from './textLayout';

/** Every character is 10px wide. */
const measure = (s: string) => s.length * 10;

describe('wrapText', () => {
	it('keeps a short line whole', () => {
		expect(wrapText('Come, Darcy.', 200, measure)).toEqual(['Come, Darcy.']);
	});

	it('wraps greedily at word boundaries', () => {
		expect(wrapText('I must have you dance', 100, measure)).toEqual(['I must', 'have you', 'dance']);
	});

	it('keeps explicit line breaks, including empty lines', () => {
		expect(wrapText('One\n\nTwo', 200, measure)).toEqual(['One', '', 'Two']);
	});

	it('breaks a word longer than the line by characters', () => {
		expect(wrapText('abcdefghij', 40, measure)).toEqual(['abcd', 'efgh', 'ij']);
	});

	it('collapses repeated spaces', () => {
		expect(wrapText('a    b', 200, measure)).toEqual(['a b']);
	});
});

describe('layoutText', () => {
	it('reports the widest line and the height of all lines', () => {
		const block = layoutText('I must have you dance', 100, 16, measure);
		expect(block).toEqual({ lines: ['I must', 'have you', 'dance'], width: 80, height: 3 * 16 * LINE_HEIGHT });
	});
});

describe('bubbleFontPx', () => {
	it.each([
		[100, 12.5],
		[350, 14.7],
		[1000, 17],
	])('panel %ipx wide letters at %fpx', (width, px) => {
		expect(bubbleFontPx(width)).toBeCloseTo(px, 5);
	});
});
