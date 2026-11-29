/*
 * Speech-bubble outline as SVG path data. The same strings feed the on-screen <svg> and canvas Path2D in the export,
 * so the downloaded comic matches the screen.
 *
 * The bubble is two shapes: a full oval body and a tail wedge whose base sits inside the body. Drawing order
 * (stroke body, stroke tail, fill body, fill tail) hides the seam, so the pair reads as one outline whose visible
 * stroke is the outer half of the stroke width.
 */

/** Full stroke width in ems; only the outer half shows. */
export const STROKE_EM = 0.34;
/** Lettering is printed matter: the same colours in both themes (--bubble, --bubble-ink). */
export const BUBBLE_FILL = '#FFFDF8';
export const BUBBLE_INK = '#2A221A';

export interface Point { x: number; y: number }
export interface Rect { x: number; y: number; w: number; h: number }

export interface BubblePaths {
	body: string;
	/** null when the tip lies inside the body (no visible tail). */
	tail: string | null;
}

/** How full the oval is: 0.5523 is a true ellipse; higher hugs the text box corners. */
const KAPPA = 0.74;

const f = (n: number) => Math.round(n * 100) / 100;

/** Deterministic small wobble per bubble, so outlines look hand-drawn but stay stable across renders. */
function wobble(seed: number, i: number): number {
	const s = Math.sin(seed * 12.9898 + i * 78.233) * 43758.5453;
	return (s - Math.floor(s)) * 2 - 1;
}

export function bodyPath(r: Rect, seed = 0): string {
	const cx = r.x + r.w / 2;
	const cy = r.y + r.h / 2;
	// Uneven radii, like the styleguide's 48% 52% 46% 54% bubble.
	const j = (i: number) => 1 + wobble(seed, i) * 0.04;
	const rxR = (r.w / 2) * j(1);
	const rxL = (r.w / 2) * j(2);
	const ryT = (r.h / 2) * j(3);
	const ryB = (r.h / 2) * j(4);
	const top = { x: cx, y: cy - ryT };
	const right = { x: cx + rxR, y: cy };
	const bottom = { x: cx, y: cy + ryB };
	const left = { x: cx - rxL, y: cy };
	return [
		`M${f(top.x)} ${f(top.y)}`,
		`C${f(cx + rxR * KAPPA)} ${f(top.y)} ${f(right.x)} ${f(cy - ryT * KAPPA)} ${f(right.x)} ${f(right.y)}`,
		`C${f(right.x)} ${f(cy + ryB * KAPPA)} ${f(cx + rxR * KAPPA)} ${f(bottom.y)} ${f(bottom.x)} ${f(bottom.y)}`,
		`C${f(cx - rxL * KAPPA)} ${f(bottom.y)} ${f(left.x)} ${f(cy + ryB * KAPPA)} ${f(left.x)} ${f(left.y)}`,
		`C${f(left.x)} ${f(cy - ryT * KAPPA)} ${f(cx - rxL * KAPPA)} ${f(top.y)} ${f(top.x)} ${f(top.y)}`,
		'Z',
	].join(' ');
}

/** True when `p` is inside the ellipse inscribed in `r` (slightly shrunk, so a tip just at the edge still shows). */
export function insideBody(r: Rect, p: Point): boolean {
	const rx = r.w / 2;
	const ry = r.h / 2;
	if (rx <= 0 || ry <= 0) return false;
	const dx = (p.x - (r.x + rx)) / rx;
	const dy = (p.y - (r.y + ry)) / ry;
	return dx * dx + dy * dy < 0.9;
}

export function tailPath(r: Rect, tip: Point): string | null {
	if (insideBody(r, tip)) return null;
	const cx = r.x + r.w / 2;
	const cy = r.y + r.h / 2;
	const angle = Math.atan2((tip.y - cy) / (r.h / 2), (tip.x - cx) / (r.w / 2));
	// Base centre: inside the body, on the way to the tip.
	const base = { x: cx + Math.cos(angle) * (r.w / 2) * 0.62, y: cy + Math.sin(angle) * (r.h / 2) * 0.62 };
	const dx = tip.x - base.x;
	const dy = tip.y - base.y;
	const len = Math.hypot(dx, dy) || 1;
	const nx = -dy / len;
	const ny = dx / len;
	const half = Math.max(5, Math.min(r.w, r.h) * 0.17);
	const b1 = { x: base.x + nx * half, y: base.y + ny * half };
	const b2 = { x: base.x - nx * half, y: base.y - ny * half };
	// Sides bow a little, like a pen-drawn tail.
	const bow = half * 0.35;
	const c1 = { x: (b1.x + tip.x) / 2 + nx * bow * 0.2, y: (b1.y + tip.y) / 2 + ny * bow * 0.2 };
	const c2 = { x: (b2.x + tip.x) / 2 + nx * bow, y: (b2.y + tip.y) / 2 + ny * bow };
	return `M${f(b1.x)} ${f(b1.y)} Q${f(c1.x)} ${f(c1.y)} ${f(tip.x)} ${f(tip.y)} Q${f(c2.x)} ${f(c2.y)} ${f(b2.x)} ${f(b2.y)} Z`;
}

export function bubblePaths(body: Rect, tip: Point, seed = 0): BubblePaths {
	return { body: bodyPath(body, seed), tail: tailPath(body, tip) };
}
