/*
 * Speech bubbles placed on a panel image. Positions are fractions (0–1) of the image, so they survive resizing and
 * scale cleanly into the exported comic. The body hugs its text until the reader resizes it; after that it keeps the
 * chosen size and only grows when the text needs more room.
 */
import type { BubbleArea, PanelLine } from '../api/types';
import type { Point, Rect } from './bubbleShape';
import { layoutText, LINE_HEIGHT, type Measure } from './textLayout';

export interface Bubble {
	id: string;
	lineIndex: number;
	speaker: string | null;
	text: string;
	/** Top-left corner of the body, fractions of the image. */
	x: number;
	y: number;
	/**
	 * Fraction of the image width. Without `h` it is the maximum body width and short text shrinks the body below it;
	 * with `h` it is the body width the reader chose.
	 */
	w: number;
	/** Minimum body height, fraction of the image height. Set once the reader resizes the bubble. */
	h?: number;
	/** Tail tip, fractions of the image. */
	tail: Point;
	/** Seed for the hand-drawn wobble of the outline. */
	seed: number;
}

/** Image in pixels plus the lettering size used on it. */
export interface Frame {
	width: number;
	height: number;
	fontPx: number;
	measure: Measure;
}

/** Everything needed to draw one bubble at a given size, in pixels. */
export interface BubbleBox {
	body: Rect;
	tip: Point;
	lines: string[];
	/** Width the text wraps to (inside the body padding). */
	textWidth: number;
	fontPx: number;
	lineHeightPx: number;
	padX: number;
	padY: number;
}

export const MAX_WIDTH = 0.62;
const MIN_WIDTH = 0.28;
/** Padding in ems: the oval needs more room left and right than top and bottom. */
const PAD_X_EM = 1.05;
const PAD_Y_EM = 0.7;

export const clamp = (v: number, lo: number, hi: number) => Math.min(hi, Math.max(lo, v));

/** Pixel geometry of a bubble's body for the given text width limit. */
function bodySize(text: string, maxBodyW: number, frame: Frame) {
	const padX = frame.fontPx * PAD_X_EM;
	const padY = frame.fontPx * PAD_Y_EM;
	const textWidth = Math.max(frame.fontPx * 2, maxBodyW - 2 * padX);
	const block = layoutText(text, textWidth, frame.fontPx, frame.measure);
	return {
		w: Math.max(block.width + 2 * padX, frame.fontPx * 3.2),
		h: block.height + 2 * padY,
		lines: block.lines,
		textWidth,
		padX,
		padY,
	};
}

/** Keeps rounding from wrapping a line that exactly fills a resized bubble. */
const WRAP_SLACK_PX = 0.01;

export function bubbleBox(b: Bubble, frame: Frame): BubbleBox {
	const sized = b.h !== undefined;
	const size = bodySize(b.text, b.w * frame.width + (sized ? WRAP_SLACK_PX : 0), frame);
	const w = sized ? Math.max(b.w * frame.width, size.w) : size.w;
	const h = Math.max((b.h ?? 0) * frame.height, size.h);
	return {
		body: { x: b.x * frame.width, y: b.y * frame.height, w, h },
		tip: { x: b.tail.x * frame.width, y: b.tail.y * frame.height },
		lines: size.lines,
		textWidth: size.textWidth,
		fontPx: frame.fontPx,
		lineHeightPx: frame.fontPx * LINE_HEIGHT,
		padX: size.padX,
		// Extra height is shared above and below, so the text stays centred.
		padY: size.padY + (h - size.h) / 2,
	};
}

/**
 * One bubble per dialog line, stacked top to bottom inside the quiet area the image review found, alternating left
 * and right. Tails start pointing down, leaning toward the middle of the panel; the reader aims them at speakers.
 */
export function initialBubbles(lines: PanelLine[], area: BubbleArea, frame: Frame, idPrefix: string): Bubble[] {
	const { width: W, height: H, fontPx } = frame;
	const ax = area.x * W;
	const ay = area.y * H;
	const aw = area.width * W;
	const maxBodyW = clamp(aw, MIN_WIDTH * W, MAX_WIDTH * W);
	const tailLen = Math.min(0.14 * H, fontPx * 2.4);
	let cursor = ay;
	return [...lines]
		.sort((a, b) => a.lineIndex - b.lineIndex)
		.map((line, i) => {
			const size = bodySize(line.text, maxBodyW, frame);
			const rightSide = i % 2 === 1 && lines.length > 1;
			const left = clamp(rightSide ? ax + aw - size.w : ax, 0, Math.max(0, W - size.w));
			const top = clamp(cursor, 0, Math.max(0, H - size.h));
			cursor = top + size.h + tailLen * 0.85;
			const cx = left + size.w / 2;
			const tip = { x: cx + (W / 2 - cx) * 0.25, y: Math.min(H - 2, top + size.h + tailLen) };
			return {
				id: `${idPrefix}-${line.lineIndex}`,
				lineIndex: line.lineIndex,
				speaker: line.speakerName,
				text: line.text,
				x: left / W,
				y: top / H,
				w: maxBodyW / W,
				tail: { x: tip.x / W, y: tip.y / H },
				seed: line.lineIndex + 1 + (area.x + area.y) * 10,
			};
		});
}

/** Moves the body by a pixel delta, carrying the tail along, keeping the body inside the image. */
export function moveBubble(b: Bubble, dxPx: number, dyPx: number, frame: Frame): Bubble {
	const box = bubbleBox(b, frame);
	const maxX = Math.max(0, 1 - box.body.w / frame.width);
	const maxY = Math.max(0, 1 - box.body.h / frame.height);
	const x = clamp(b.x + dxPx / frame.width, 0, maxX);
	const y = clamp(b.y + dyPx / frame.height, 0, maxY);
	return {
		...b,
		x,
		y,
		tail: { x: clamp(b.tail.x + (x - b.x), 0, 1), y: clamp(b.tail.y + (y - b.y), 0, 1) },
	};
}

/**
 * Moves the body's bottom-right corner by a pixel delta, inside the image. The body never gets narrower than its
 * longest word or lower than its wrapped text; it moves up only when that text no longer fits below its top edge.
 * The tail tip stays where it is.
 */
export function resizeBubble(b: Bubble, dxPx: number, dyPx: number, frame: Frame): Bubble {
	const { body, padX } = bubbleBox(b, frame);
	const words = b.text.split(/\s+/).filter(Boolean);
	const minW = Math.max(frame.fontPx * 3.2, Math.max(0, ...words.map(frame.measure)) + 2 * padX);
	const width = clamp(body.w + dxPx, minW, frame.width - body.x);
	const minH = bodySize(b.text, width + WRAP_SLACK_PX, frame).h;
	const height = Math.max(minH, Math.min(body.h + dyPx, frame.height - body.y));
	return {
		...b,
		y: Math.min(b.y, Math.max(0, 1 - height / frame.height)),
		w: width / frame.width,
		h: height / frame.height,
	};
}

/** Puts the tail tip at a point (fractions), kept inside the image. */
export function aimTail(b: Bubble, tip: Point): Bubble {
	return { ...b, tail: { x: clamp(tip.x, 0, 1), y: clamp(tip.y, 0, 1) } };
}

/** After the text changed, keeps the body inside the image. */
export function fitInside(b: Bubble, frame: Frame): Bubble {
	return moveBubble(b, 0, 0, frame);
}
