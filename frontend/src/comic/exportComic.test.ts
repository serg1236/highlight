import { describe, expect, it } from 'vitest';
import { packRows } from './exportComic';

/** 6 tracks of 100px with 20px gaps: inner width 700. */
const INNER = 700;
const GAP = 20;
const square = (_: number, w: number) => w;

describe('packRows', () => {
	it('fills a row with spans that add up to six', () => {
		const { cells, height } = packRows([4, 2], INNER, GAP, square);
		expect(cells.map(({ x, y, w }) => ({ x, y, w }))).toEqual([
			{ x: 0, y: 0, w: 460 },
			{ x: 480, y: 0, w: 220 },
		]);
		expect(height).toBe(460);
	});

	it('starts a new row when the next panel does not fit, like CSS grid auto-flow', () => {
		const { cells } = packRows([6, 4, 3], INNER, GAP, () => 50);
		expect(cells.map((c) => [c.x, c.y])).toEqual([[0, 0], [0, 70], [0, 140]]);
	});

	it('makes each row as tall as its tallest cell', () => {
		const { cells, height } = packRows([3, 3, 6], INNER, GAP, (i) => [100, 180, 40][i]);
		expect(cells[2].y).toBe(180 + GAP);
		expect(height).toBe(180 + GAP + 40);
	});

	it('handles an empty comic', () => {
		expect(packRows([], INNER, GAP, square)).toEqual({ cells: [], height: 0 });
	});
});
