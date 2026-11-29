/*
 * Text wrapping shared by the on-screen bubbles and the exported image, so both break lines in the same places.
 * Widths come from a measure function (canvas measureText in the app, a fake in tests).
 */

export type Measure = (text: string) => number;

/** Comic lettering font, the same stack as --font-letter. */
export const LETTER_FONT = 'Pangolin, "Comic Neue", ui-rounded, sans-serif';
export const LINE_HEIGHT = 1.22;

/** Bubble font size for a panel of the given width, as `.bubble` in components.css: clamp(12.5px, 4.2cqi, 17px). */
export const bubbleFontPx = (panelWidthPx: number): number => Math.min(17, Math.max(12.5, panelWidthPx * 0.042));

/** Greedy word wrap. Keeps explicit line breaks; breaks a word that is longer than the line by characters. */
export function wrapText(text: string, maxWidth: number, measure: Measure): string[] {
	const out: string[] = [];
	for (const paragraph of text.split('\n')) {
		const words = paragraph.split(/\s+/).filter(Boolean);
		if (words.length === 0) {
			out.push('');
			continue;
		}
		let line = '';
		for (const word of words) {
			const candidate = line ? `${line} ${word}` : word;
			if (measure(candidate) <= maxWidth) {
				line = candidate;
				continue;
			}
			if (line) out.push(line);
			line = '';
			if (measure(word) <= maxWidth) {
				line = word;
				continue;
			}
			for (const ch of word) {
				if (line && measure(line + ch) > maxWidth) {
					out.push(line);
					line = '';
				}
				line += ch;
			}
		}
		out.push(line);
	}
	return out;
}

export interface TextBlock {
	lines: string[];
	/** Width of the longest line. */
	width: number;
	height: number;
}

export function layoutText(text: string, maxWidth: number, fontPx: number, measure: Measure): TextBlock {
	const lines = wrapText(text, maxWidth, measure);
	const width = Math.min(maxWidth, Math.max(0, ...lines.map(measure)));
	return { lines, width, height: lines.length * fontPx * LINE_HEIGHT };
}

let ctx: CanvasRenderingContext2D | null = null;

/** Measure function for the lettering font at a given size, backed by a shared canvas. */
export function canvasMeasure(fontPx: number): Measure {
	ctx ??= document.createElement('canvas').getContext('2d');
	const font = `${fontPx}px ${LETTER_FONT}`;
	return (s: string) => {
		if (!ctx) return s.length * fontPx * 0.5;
		ctx.font = font;
		return ctx.measureText(s).width;
	};
}
