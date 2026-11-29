import { describe, expect, it } from 'vitest';
import { bodyPath, bubblePaths, insideBody, tailPath } from './bubbleShape';

const body = { x: 100, y: 50, w: 200, h: 80 };

describe('bodyPath', () => {
	it('is one closed path of four curves', () => {
		const d = bodyPath(body, 3);
		expect(d.startsWith('M')).toBe(true);
		expect(d.endsWith('Z')).toBe(true);
		expect(d.match(/C/g)).toHaveLength(4);
	});

	it('is stable for the same seed', () => {
		expect(bodyPath(body, 7)).toBe(bodyPath(body, 7));
	});

	it('stays close to the box', () => {
		const numbers = bodyPath(body, 2).match(/-?\d+(\.\d+)?/g)!.map(Number);
		const xs = numbers.filter((_, i) => i % 2 === 0);
		const ys = numbers.filter((_, i) => i % 2 === 1);
		expect(Math.min(...xs)).toBeGreaterThan(body.x - body.w * 0.05);
		expect(Math.max(...xs)).toBeLessThan(body.x + body.w * 1.05);
		expect(Math.min(...ys)).toBeGreaterThan(body.y - body.h * 0.05);
		expect(Math.max(...ys)).toBeLessThan(body.y + body.h * 1.05);
	});
});

describe('tailPath', () => {
	it('ends exactly at the tip', () => {
		const d = tailPath(body, { x: 180, y: 200 })!;
		expect(d).toContain('180 200');
		expect(d.endsWith('Z')).toBe(true);
	});

	it('is absent when the tip is inside the body', () => {
		expect(insideBody(body, { x: 200, y: 90 })).toBe(true);
		expect(tailPath(body, { x: 200, y: 90 })).toBeNull();
	});

	it('starts inside the body so the seam is hidden', () => {
		const [x, y] = tailPath(body, { x: 400, y: 90 })!.slice(1).split(' ').map(Number);
		expect(insideBody(body, { x, y })).toBe(true);
	});
});

describe('bubblePaths', () => {
	it('returns body and tail', () => {
		const p = bubblePaths(body, { x: 120, y: 220 }, 1);
		expect(p.body).toBe(bodyPath(body, 1));
		expect(p.tail).toBe(tailPath(body, { x: 120, y: 220 }));
	});
});
