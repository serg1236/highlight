/*
 * Composes a whole comic into one PNG: a title header, then the panels in the same 6-track grid as the screen,
 * lettered with the reader's current bubbles.
 */
import type { PanelAspect } from '../api/types';
import { bubbleBox, type Bubble, type Frame } from './bubbleModel';
import { BUBBLE_FILL, BUBBLE_INK, bubblePaths, STROKE_EM } from './bubbleShape';
import { LETTER_FONT, LINE_HEIGHT, wrapText, type Measure } from './textLayout';

export const SPAN: Record<PanelAspect, number> = { WIDE: 6, LANDSCAPE: 4, SQUARE: 3, PORTRAIT: 2 };
export const ASPECT: Record<PanelAspect, number> = { WIDE: 16 / 9, LANDSCAPE: 4 / 3, SQUARE: 1, PORTRAIT: 3 / 4 };
const TRACKS = 6;

export interface CaptionLine { lineIndex: number; speaker: string | null; text: string }

export interface ExportPanel {
	aspect: PanelAspect;
	imageUrl: string | null;
	bubbles: Bubble[];
	/** Dialog shown under the image when the panel has no bubble area. */
	captions: CaptionLine[] | null;
	/** Lettering size as a fraction of the panel width, as measured on screen. */
	fontFraction: number;
}

export interface Cell { index: number; x: number; y: number; w: number; h: number }

/**
 * Places items in rows like CSS grid auto-flow: in order, a new row when the next span does not fit.
 * Row height is the tallest cell; cells keep their own height and align to the top.
 */
export function packRows(spans: number[], innerWidth: number, gap: number, heightOf: (index: number, width: number) => number): { cells: Cell[]; height: number } {
	const track = (innerWidth - gap * (TRACKS - 1)) / TRACKS;
	const cells: Cell[] = [];
	let col = 0;
	let y = 0;
	let rowH = 0;
	spans.forEach((raw, index) => {
		const span = Math.min(TRACKS, Math.max(1, raw));
		if (col + span > TRACKS) {
			y += rowH + gap;
			col = 0;
			rowH = 0;
		}
		const w = span * track + (span - 1) * gap;
		const h = heightOf(index, w);
		cells.push({ index, x: col * (track + gap), y, w, h });
		rowH = Math.max(rowH, h);
		col += span;
	});
	return { cells, height: cells.length ? y + rowH : 0 };
}

const PAPER = '#FAF4E8';
const CARD = '#FFFBF3';
const INK = '#33291F';
const INK_SOFT = '#6B5D4F';
const MAX_AREA = 16_000_000; // Safari's canvas limit is 16,777,216 pixels.

function loadImage(url: string): Promise<HTMLImageElement | null> {
	return new Promise((resolve) => {
		const img = new Image();
		if (/^https?:/.test(url) && new URL(url).origin !== location.origin) img.crossOrigin = 'anonymous';
		img.onload = () => resolve(img);
		img.onerror = () => resolve(null);
		img.src = url;
	});
}

const measureWith = (ctx: CanvasRenderingContext2D, font: string): Measure => (s) => {
	ctx.font = font;
	return ctx.measureText(s).width;
};

/** Draws the image like CSS object-fit: cover, as the screen does inside the panel frame. */
function drawCover(ctx: CanvasRenderingContext2D, img: HTMLImageElement, x: number, y: number, w: number, h: number) {
	const scale = Math.max(w / img.naturalWidth, h / img.naturalHeight);
	const sw = w / scale;
	const sh = h / scale;
	ctx.drawImage(img, (img.naturalWidth - sw) / 2, (img.naturalHeight - sh) / 2, sw, sh, x, y, w, h);
}

function roundRect(ctx: CanvasRenderingContext2D, x: number, y: number, w: number, h: number, r: number) {
	ctx.beginPath();
	ctx.roundRect(x, y, w, h, r);
}

interface Header { title: string; subtitle: string }

interface Plan {
	width: number;
	height: number;
	pad: number;
	gap: number;
	titleFont: string;
	subFont: string;
	titleLines: string[];
	titleLH: number;
	subLH: number;
	headerH: number;
	cells: (Cell & { imageH: number; stripLines: string[][]; stripFont: number })[];
}

function plan(ctx: CanvasRenderingContext2D, width: number, header: Header, panels: ExportPanel[], images: (HTMLImageElement | null)[]): Plan {
	const k = width / 2400;
	const pad = 72 * k;
	const gap = 28 * k;
	const titlePx = 68 * k;
	const subPx = 30 * k;
	const titleFont = `${titlePx}px ${LETTER_FONT}`;
	const subFont = `600 ${subPx}px Nunito, ui-rounded, system-ui, sans-serif`;
	const inner = width - 2 * pad;
	const titleLines = wrapText(header.title, inner, measureWith(ctx, titleFont));
	const titleLH = titlePx * 1.15;
	const subLH = subPx * 1.4;
	const headerH = titleLines.length * titleLH + subLH + 40 * k;

	const extra = new Map<number, { imageH: number; stripLines: string[][]; stripFont: number }>();
	const packed = packRows(panels.map((p) => SPAN[p.aspect]), inner, gap, (i, w) => {
		const p = panels[i];
		const img = images[i];
		const imageH = w / ASPECT[p.aspect];
		const stripFont = p.fontFraction * w;
		let stripLines: string[][] = [];
		let stripH = 0;
		if (img && p.captions?.length) {
			const m = measureWith(ctx, `${stripFont}px ${LETTER_FONT}`);
			stripLines = p.captions.map((c) => wrapText(`${c.speaker ? `${c.speaker}: ` : ''}${c.text}`, w - stripFont * 2, m));
			stripH = stripLines.flat().length * stripFont * LINE_HEIGHT + stripFont * 1.2 + (stripLines.length - 1) * stripFont * 0.4;
		}
		extra.set(i, { imageH, stripLines, stripFont });
		return imageH + stripH;
	});
	return {
		width,
		height: Math.ceil(pad + headerH + packed.height + pad),
		pad,
		gap,
		titleFont,
		subFont,
		titleLines,
		titleLH,
		subLH,
		headerH,
		cells: packed.cells.map((c) => ({ ...c, ...extra.get(c.index)! })),
	};
}

function drawBubbles(ctx: CanvasRenderingContext2D, bubbles: Bubble[], frame: Frame) {
	const stroke = frame.fontPx * STROKE_EM;
	for (const b of bubbles) {
		const box = bubbleBox(b, frame);
		const p = bubblePaths(box.body, box.tip, b.seed);
		const body = new Path2D(p.body);
		const tail = p.tail ? new Path2D(p.tail) : null;
		ctx.lineWidth = stroke;
		ctx.lineJoin = 'round';
		ctx.strokeStyle = BUBBLE_INK;
		ctx.fillStyle = BUBBLE_FILL;
		ctx.stroke(body);
		if (tail) ctx.stroke(tail);
		ctx.fill(body);
		if (tail) ctx.fill(tail);
		ctx.fillStyle = BUBBLE_INK;
		ctx.font = `${box.fontPx}px ${LETTER_FONT}`;
		ctx.textAlign = 'center';
		ctx.textBaseline = 'middle';
		const cx = box.body.x + box.body.w / 2;
		box.lines.forEach((line, i) => {
			ctx.fillText(line, cx, box.body.y + box.padY + (i + 0.5) * box.lineHeightPx);
		});
	}
}

/** Renders the comic and returns it as a PNG blob. */
export async function renderComic(header: Header, panels: ExportPanel[]): Promise<Blob> {
	await Promise.all([
		document.fonts.load(`40px ${LETTER_FONT}`),
		document.fonts.load('600 30px Nunito'),
	]).catch(() => undefined);
	const images = await Promise.all(panels.map((p) => (p.imageUrl ? loadImage(p.imageUrl) : Promise.resolve(null))));

	const canvas = document.createElement('canvas');
	const ctx = canvas.getContext('2d');
	if (!ctx) throw new Error('Canvas is not available');

	let layout = plan(ctx, 2400, header, panels, images);
	if (layout.width * layout.height > MAX_AREA) {
		const width = Math.floor(2400 * Math.sqrt(MAX_AREA / (layout.width * layout.height)) * 0.98);
		layout = plan(ctx, width, header, panels, images);
	}
	canvas.width = layout.width;
	canvas.height = layout.height;
	const k = layout.width / 2400;

	ctx.fillStyle = PAPER;
	ctx.fillRect(0, 0, canvas.width, canvas.height);

	// Header
	let y = layout.pad;
	ctx.fillStyle = INK;
	ctx.textAlign = 'left';
	ctx.textBaseline = 'top';
	ctx.font = layout.titleFont;
	for (const line of layout.titleLines) {
		ctx.fillText(line, layout.pad, y);
		y += layout.titleLH;
	}
	ctx.font = layout.subFont;
	ctx.fillStyle = INK_SOFT;
	ctx.fillText(header.subtitle, layout.pad, y + 6 * k);
	y += layout.subLH + 18 * k;
	ctx.fillStyle = INK;
	ctx.fillRect(layout.pad, y, layout.width - 2 * layout.pad, 4 * k);
	const top = layout.pad + layout.headerH;

	// Panels
	const border = 6 * k;
	for (const cell of layout.cells) {
		const p = panels[cell.index];
		const img = images[cell.index];
		const x = layout.pad + cell.x;
		const cy = top + cell.y;
		ctx.save();
		roundRect(ctx, x, cy, cell.w, cell.h, 4 * k);
		ctx.clip();
		ctx.fillStyle = CARD;
		ctx.fillRect(x, cy, cell.w, cell.h);
		if (img) {
			drawCover(ctx, img, x, cy, cell.w, cell.imageH);
			ctx.translate(x, cy);
			const fontPx = p.fontFraction * cell.w;
			const font = `${fontPx}px ${LETTER_FONT}`;
			drawBubbles(ctx, p.bubbles, { width: cell.w, height: cell.imageH, fontPx, measure: measureWith(ctx, font) });
			// Caption strip under the image
			if (cell.stripLines.length) {
				ctx.fillStyle = INK;
				ctx.fillRect(0, cell.imageH, cell.w, border / 2);
				ctx.font = `${cell.stripFont}px ${LETTER_FONT}`;
				ctx.fillStyle = BUBBLE_INK;
				ctx.textAlign = 'left';
				ctx.textBaseline = 'middle';
				const lh = cell.stripFont * LINE_HEIGHT;
				let ly = cell.imageH + cell.stripFont * 0.6;
				for (const rows of cell.stripLines) {
					for (const row of rows) {
						ctx.fillText(row, cell.stripFont, ly + lh / 2);
						ly += lh;
					}
					ly += cell.stripFont * 0.4;
				}
			}
		} else {
			ctx.fillStyle = INK_SOFT;
			ctx.font = `600 ${32 * k}px Nunito, sans-serif`;
			ctx.textAlign = 'center';
			ctx.textBaseline = 'middle';
			ctx.fillText('Not drawn', x + cell.w / 2, cy + cell.h / 2);
		}
		ctx.restore();
		ctx.lineWidth = border;
		ctx.strokeStyle = INK;
		roundRect(ctx, x, cy, cell.w, cell.h, 4 * k);
		ctx.stroke();
	}

	return new Promise((resolve, reject) => canvas.toBlob((b) => (b ? resolve(b) : reject(new Error('Could not encode the image'))), 'image/png'));
}

export function downloadBlob(blob: Blob, filename: string) {
	const url = URL.createObjectURL(blob);
	const a = document.createElement('a');
	a.href = url;
	a.download = filename;
	document.body.appendChild(a);
	a.click();
	a.remove();
	setTimeout(() => URL.revokeObjectURL(url), 10_000);
}
