import { useEffect, useLayoutEffect, useMemo, useRef, useState } from 'react';
import type { BubbleArea, PanelLine } from '../api/types';
import { aimTail, bubbleBox, fitInside, initialBubbles, moveBubble, resizeBubble, type Bubble, type Frame } from './bubbleModel';
import { BUBBLE_FILL, BUBBLE_INK, bubblePaths, STROKE_EM } from './bubbleShape';
import { bubbleFontPx, canvasMeasure, LETTER_FONT, LINE_HEIGHT } from './textLayout';

function useFontsReady(): boolean {
	const probe = `16px ${LETTER_FONT}`;
	const [ready, setReady] = useState(() => typeof document === 'undefined' || document.fonts.check(probe));
	useEffect(() => {
		if (ready) return;
		let alive = true;
		document.fonts.load(probe).finally(() => alive && setReady(true));
		return () => { alive = false; };
	}, [ready, probe]);
	return ready;
}

interface Drag { pointerId: number; startX: number; startY: number; bubble: Bubble; moved: boolean }

interface Props {
	/** Stable key of the image the bubbles belong to. */
	imageKey: string;
	lines: PanelLine[];
	area: BubbleArea;
	bubbles: Bubble[] | undefined;
	/** Every change, while a gesture is still going on too. */
	onChange: (bubbles: Bubble[], initial?: boolean) => void;
	/** A finished change worth saving: a move, resize or tail aim on release, a key press, or text on blur. */
	onCommit: (bubbles: Bubble[]) => void;
	/** Preview: bubbles show but cannot be selected, moved or edited. */
	readOnly: boolean;
	/** Line read aloud, whose bubble glows; null when none. */
	speakingLineIndex: number | null;
}

export function BubbleLayer({ imageKey, lines, area, bubbles, onChange, onCommit, readOnly, speakingLineIndex }: Props) {
	const ref = useRef<HTMLDivElement>(null);
	const [size, setSize] = useState<{ w: number; h: number } | null>(null);
	const fontsReady = useFontsReady();
	const [selected, setSelected] = useState<string | null>(null);
	const [editing, setEditing] = useState<string | null>(null);
	const [draft, setDraft] = useState('');
	const drag = useRef<Drag | null>(null);
	const tailDrag = useRef<{ pointerId: number; moved: boolean } | null>(null);
	const sizeDrag = useRef<Drag | null>(null);
	const editor = useRef<HTMLDivElement>(null);
	// The newest list, so a commit right after a change sends that change even before the parent re-renders.
	const latest = useRef(bubbles);
	latest.current = bubbles;

	useLayoutEffect(() => {
		const el = ref.current;
		if (!el) return;
		const update = () => {
			const r = el.getBoundingClientRect();
			if (r.width > 0 && r.height > 0) setSize((s) => (s && s.w === r.width && s.h === r.height ? s : { w: r.width, h: r.height }));
		};
		update();
		const ro = new ResizeObserver(update);
		ro.observe(el);
		return () => ro.disconnect();
	}, []);

	const frame = useMemo<Frame | null>(() => {
		if (!size || !fontsReady) return null;
		const fontPx = bubbleFontPx(size.w);
		return { width: size.w, height: size.h, fontPx, measure: canvasMeasure(fontPx) };
	}, [size, fontsReady]);

	useEffect(() => {
		if (frame && !bubbles) onChange(initialBubbles(lines, area, frame, imageKey), true);
	}, [frame, bubbles, lines, area, imageKey, onChange]);

	useEffect(() => {
		if (!readOnly) return;
		setSelected(null);
		setEditing(null);
	}, [readOnly]);

	// Put the caret at the end of the text when editing starts.
	useEffect(() => {
		const el = editor.current;
		if (!editing || !el) return;
		el.focus();
		const range = document.createRange();
		range.selectNodeContents(el);
		range.collapse(false);
		const sel = window.getSelection();
		sel?.removeAllRanges();
		sel?.addRange(range);
	}, [editing]);

	const replace = (next: Bubble) => {
		if (!latest.current) return;
		const list = latest.current.map((b) => (b.id === next.id ? next : b));
		latest.current = list;
		onChange(list);
	};

	const commit = () => {
		if (latest.current) onCommit(latest.current);
	};

	const startEdit = (b: Bubble) => {
		setSelected(b.id);
		setDraft(b.text);
		setEditing(b.id);
	};

	const commitEdit = (b: Bubble) => {
		if (!frame) return;
		const text = draft.replace(/\s+$/, '');
		const next = fitInside({ ...b, text: text.trim() ? text : b.text }, frame);
		setEditing(null);
		if (next.text === b.text && next.x === b.x && next.y === b.y) return;
		replace(next);
		commit();
	};

	const onBodyDown = (e: React.PointerEvent, b: Bubble) => {
		if (editing === b.id || e.button !== 0) return;
		e.preventDefault();
		(e.currentTarget as HTMLElement).focus();
		e.currentTarget.setPointerCapture(e.pointerId);
		setSelected(b.id);
		drag.current = { pointerId: e.pointerId, startX: e.clientX, startY: e.clientY, bubble: b, moved: false };
	};

	const onBodyMove = (e: React.PointerEvent) => {
		const d = drag.current;
		if (!d || d.pointerId !== e.pointerId || !frame) return;
		const dx = e.clientX - d.startX;
		const dy = e.clientY - d.startY;
		if (!d.moved && Math.hypot(dx, dy) < 4) return;
		d.moved = true;
		replace(moveBubble(d.bubble, dx, dy, frame));
	};

	const onBodyUp = (e: React.PointerEvent, b: Bubble) => {
		const d = drag.current;
		if (!d || d.pointerId !== e.pointerId) return;
		drag.current = null;
		if (d.moved) commit();
		else startEdit(b);
	};

	const onTailMove = (e: React.PointerEvent, b: Bubble) => {
		const d = tailDrag.current;
		if (!d || d.pointerId !== e.pointerId || !ref.current) return;
		d.moved = true;
		const r = ref.current.getBoundingClientRect();
		replace(aimTail(b, { x: (e.clientX - r.left) / r.width, y: (e.clientY - r.top) / r.height }));
	};

	/** Resizes from `from` (the bubble as the gesture began) without touching text typed since. */
	const resize = (current: Bubble, from: Bubble, dxPx: number, dyPx: number) => {
		if (!frame) return;
		const { y, w, h } = resizeBubble(editing === current.id ? { ...from, text: draft } : from, dxPx, dyPx, frame);
		replace({ ...current, y, w, h });
	};

	const onSizeDown = (e: React.PointerEvent, b: Bubble) => {
		if (e.button !== 0) return;
		e.preventDefault();
		e.currentTarget.setPointerCapture(e.pointerId);
		setSelected(b.id);
		sizeDrag.current = { pointerId: e.pointerId, startX: e.clientX, startY: e.clientY, bubble: b, moved: false };
	};

	const onSizeMove = (e: React.PointerEvent, b: Bubble) => {
		const d = sizeDrag.current;
		if (!d || d.pointerId !== e.pointerId) return;
		d.moved = true;
		resize(b, d.bubble, e.clientX - d.startX, e.clientY - d.startY);
	};

	/** Ends a resize or tail drag, saving it when the pointer moved. */
	const endDrag = (drag: React.MutableRefObject<{ pointerId: number; moved: boolean } | null>, e: React.PointerEvent) => {
		const d = drag.current;
		if (!d || d.pointerId !== e.pointerId) return;
		drag.current = null;
		if (d.moved) commit();
	};

	const onSizeKey = (e: React.KeyboardEvent, b: Bubble) => {
		const step = e.shiftKey ? 0.05 : 0.01;
		const delta = { ArrowLeft: [-step, 0], ArrowRight: [step, 0], ArrowUp: [0, -step], ArrowDown: [0, step] }[e.key];
		if (!delta || !frame) return;
		e.preventDefault();
		resize(b, b, delta[0] * frame.width, delta[1] * frame.height);
		commit();
	};

	const onBodyKey = (e: React.KeyboardEvent, b: Bubble) => {
		if (!frame || editing === b.id) return;
		if (e.key === 'Enter') {
			e.preventDefault();
			startEdit(b);
			return;
		}
		const step = e.shiftKey ? 0.05 : 0.01;
		const delta = { ArrowLeft: [-step, 0], ArrowRight: [step, 0], ArrowUp: [0, -step], ArrowDown: [0, step] }[e.key];
		if (!delta) return;
		e.preventDefault();
		replace(moveBubble(b, delta[0] * frame.width, delta[1] * frame.height, frame));
		commit();
	};

	const onTailKey = (e: React.KeyboardEvent, b: Bubble) => {
		const step = e.shiftKey ? 0.05 : 0.01;
		const delta = { ArrowLeft: [-step, 0], ArrowRight: [step, 0], ArrowUp: [0, -step], ArrowDown: [0, step] }[e.key];
		if (!delta) return;
		e.preventDefault();
		replace(aimTail(b, { x: b.tail.x + delta[0], y: b.tail.y + delta[1] }));
		commit();
	};

	const shown = frame && bubbles ? bubbles : [];
	const stroke = frame ? frame.fontPx * STROKE_EM : 0;

	return (
		<div ref={ref} className="bubble-layer" onPointerDown={(e) => { if (e.target === e.currentTarget) setSelected(null); }}>
			{frame && (
				<svg className="bubble-layer__art" viewBox={`0 0 ${frame.width} ${frame.height}`} width={frame.width} height={frame.height} aria-hidden="true">
					{shown.map((b) => {
						const box = bubbleBox(editing === b.id ? { ...b, text: draft } : b, frame);
						const p = bubblePaths(box.body, box.tip, b.seed);
						return (
							<g key={b.id} className={b.lineIndex === speakingLineIndex ? 'is-speaking' : undefined}>
								<path d={p.body} fill="none" stroke={BUBBLE_INK} strokeWidth={stroke} strokeLinejoin="round" />
								{p.tail && <path d={p.tail} fill="none" stroke={BUBBLE_INK} strokeWidth={stroke} strokeLinejoin="round" />}
								<path d={p.body} fill={BUBBLE_FILL} />
								{p.tail && <path d={p.tail} fill={BUBBLE_FILL} />}
							</g>
						);
					})}
				</svg>
			)}
			{frame && shown.map((b) => {
				const isEditing = editing === b.id;
				const box = bubbleBox(isEditing ? { ...b, text: draft } : b, frame);
				const textStyle: React.CSSProperties = {
					left: box.body.x + box.body.w / 2 - box.textWidth / 2,
					top: box.body.y + box.padY,
					width: box.textWidth,
					fontSize: box.fontPx,
					lineHeight: LINE_HEIGHT,
				};
				const speaking = b.lineIndex === speakingLineIndex ? ' is-speaking' : '';
				if (readOnly) {
					return (
						<div key={b.id} className={`lb lb--read${speaking}`}>
							<div className="lb__body" style={{ left: box.body.x, top: box.body.y, width: box.body.w, height: box.body.h }} />
							<div className="lb__text" style={textStyle}>
								{box.lines.map((line, i) => <span key={i}>{line || ' '}</span>)}
							</div>
						</div>
					);
				}
				return (
					<div key={b.id} className={`lb${selected === b.id ? ' is-selected' : ''}${isEditing ? ' is-editing' : ''}${speaking}`}>
						<div
							className="lb__body"
							style={{ left: box.body.x, top: box.body.y, width: box.body.w, height: box.body.h }}
							tabIndex={0}
							role="button"
							aria-label={`Speech bubble${b.speaker ? ` for ${b.speaker}` : ''}: ${b.text}. Drag or use arrow keys to move, Enter to edit.`}
							onPointerDown={(e) => onBodyDown(e, b)}
							onPointerMove={onBodyMove}
							onPointerUp={(e) => onBodyUp(e, b)}
							onPointerCancel={() => { drag.current = null; }}
							onKeyDown={(e) => onBodyKey(e, b)}
							onFocus={() => setSelected(b.id)}
						/>
						{isEditing ? (
							<div
								ref={editor}
								className="lb__text lb__text--edit"
								style={textStyle}
								contentEditable="plaintext-only"
								suppressContentEditableWarning
								role="textbox"
								aria-multiline="true"
								aria-label="Bubble text"
								onInput={(e) => setDraft((e.target as HTMLDivElement).innerText)}
								onBlur={() => commitEdit(b)}
								onKeyDown={(e) => { if (e.key === 'Escape') (e.target as HTMLElement).blur(); }}
							>
								{b.text}
							</div>
						) : (
							<div className="lb__text" style={textStyle} aria-hidden="true">
								{box.lines.map((line, i) => <span key={i}>{line || ' '}</span>)}
							</div>
						)}
						<button
							type="button"
							className="lb__size"
							style={{ left: box.body.x + box.body.w, top: box.body.y + box.body.h }}
							aria-label="Bubble size. Drag or use arrow keys to change its width and height."
							onPointerDown={(e) => onSizeDown(e, b)}
							onPointerMove={(e) => onSizeMove(e, b)}
							onPointerUp={(e) => endDrag(sizeDrag, e)}
							onPointerCancel={() => { sizeDrag.current = null; }}
							onFocus={() => setSelected(b.id)}
							onKeyDown={(e) => onSizeKey(e, b)}
						/>
						<button
							type="button"
							className="lb__knob"
							style={{ left: box.tip.x, top: box.tip.y }}
							aria-label="Tail tip. Drag or use arrow keys to aim it at the speaker."
							onPointerDown={(e) => { e.preventDefault(); e.currentTarget.setPointerCapture(e.pointerId); tailDrag.current = { pointerId: e.pointerId, moved: false }; setSelected(b.id); }}
							onPointerMove={(e) => onTailMove(e, b)}
							onPointerUp={(e) => endDrag(tailDrag, e)}
							onPointerCancel={() => { tailDrag.current = null; }}
							onFocus={() => setSelected(b.id)}
							onKeyDown={(e) => onTailKey(e, b)}
						/>
					</div>
				);
			})}
		</div>
	);
}
