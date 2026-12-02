import { useCallback, useLayoutEffect, useRef, useState } from 'react';
import { apiUrl } from '../api/client';
import type { Panel, PanelImage } from '../api/types';
import { BeamWait } from '../components/ui';
import type { Bubble } from './bubbleModel';
import { BubbleLayer } from './BubbleLayer';
import { ASPECT, type CaptionLine } from './exportComic';
import { bubbleFontPx } from './textLayout';

export const aspectCss = (p: Panel) => ({ WIDE: '16/9', LANDSCAPE: '4/3', SQUARE: '1/1', PORTRAIT: '3/4' })[p.aspect];

export const defaultCaptions = (p: Panel): CaptionLine[] =>
	[...p.lines].sort((a, b) => a.lineIndex - b.lineIndex).map((l) => ({ lineIndex: l.lineIndex, speaker: l.speakerName, text: l.text }));

function CaptionStrip({ lines, fontPx, onChange, readOnly, speakingLineIndex }: {
	lines: CaptionLine[]; fontPx: number; onChange: (lines: CaptionLine[]) => void; readOnly: boolean; speakingLineIndex: number | null;
}) {
	return (
		<div className="caption-strip" style={{ fontSize: fontPx }}>
			{lines.map((l, i) => (
				<p key={i} className={l.lineIndex === speakingLineIndex ? 'is-speaking' : undefined}>
					{l.speaker && <b>{l.speaker}: </b>}
					{readOnly ? <span>{l.text}</span> : <span
						contentEditable="plaintext-only"
						suppressContentEditableWarning
						role="textbox"
						aria-label={`Line${l.speaker ? ` of ${l.speaker}` : ''}`}
						onBlur={(e) => {
							const text = e.currentTarget.innerText.trim();
							if (!text) e.currentTarget.innerText = l.text;
							else if (text !== l.text) onChange(lines.map((x, j) => (j === i ? { ...x, text } : x)));
						}}
						onKeyDown={(e) => { if (e.key === 'Escape' || e.key === 'Enter') { e.preventDefault(); e.currentTarget.blur(); } }}
					>
						{l.text}
					</span>}
				</p>
			))}
		</div>
	);
}

interface Props {
	panel: Panel;
	image: PanelImage | undefined;
	bubbles: Bubble[] | undefined;
	captions: CaptionLine[] | undefined;
	onBubbles: (image: PanelImage, bubbles: Bubble[], initial?: boolean) => void;
	/** A finished bubble change, to save. */
	onCommitBubbles: (image: PanelImage, bubbles: Bubble[]) => void;
	/** Caption text changed (on blur), to save. */
	onCaptions: (image: PanelImage, lines: CaptionLine[]) => void;
	onFontFraction: (panelId: number, fraction: number) => void;
	/** Preview: the lettering shows but cannot be moved or edited. */
	readOnly?: boolean;
	/** Dialog line being read aloud, whose bubble or caption glows; null when none. */
	speakingLineIndex?: number | null;
}

export const imageKey = (img: PanelImage) => `img-${img.id}`;

/** One comic panel: the drawn image lettered with movable bubbles, or a placeholder while it is (re)drawn. */
export function ComicPanel({
	panel, image, bubbles, captions, onBubbles, onCommitBubbles, onCaptions, onFontFraction, readOnly = false, speakingLineIndex = null,
}: Props) {
	const art = useRef<HTMLDivElement>(null);
	const [width, setWidth] = useState(0);
	const latest = panel.images[panel.images.length - 1];
	// True while the first picture or a newer version of it is being drawn.
	const working = latest?.status === 'PENDING' || latest?.status === 'GENERATING';

	useLayoutEffect(() => {
		const el = art.current;
		if (!el) return;
		const update = () => {
			const w = el.getBoundingClientRect().width;
			if (w > 0) {
				setWidth(w);
				onFontFraction(panel.id, bubbleFontPx(w) / w);
			}
		};
		update();
		const ro = new ResizeObserver(update);
		ro.observe(el);
		return () => ro.disconnect();
	}, [panel.id, onFontFraction, image?.id, working]);

	const key = image ? imageKey(image) : '';
	const setBubbles = useCallback((list: Bubble[], initial?: boolean) => image && onBubbles(image, list, initial), [onBubbles, image]);
	const commitBubbles = useCallback((list: Bubble[]) => image && onCommitBubbles(image, list), [onCommitBubbles, image]);
	const setCaptions = useCallback((list: CaptionLine[]) => image && onCaptions(image, list), [onCaptions, image]);

	if (working || !image?.imageUrl) {
		const failed = panel.images.length > 0 && panel.images.every((i) => i.status === 'FAILED');
		return (
			<BeamWait ratio={aspectCss(panel)} still={failed}>
				{working ? (
					<>Drawing…{latest.attempts > 1 ? <><br />attempt {latest.attempts}</> : null}</>
				) : failed ? (
					<>No picture{latest.errorMessage ? <><br /><small>{latest.errorMessage}</small></> : null}</>
				) : 'Waiting to be drawn'}
			</BeamWait>
		);
	}

	const strip = !image.bubbleArea && panel.lines.length > 0;
	return (
		<div className="panel">
			<div className="panel__art" ref={art} style={{ aspectRatio: String(ASPECT[panel.aspect]) }}>
				<img src={apiUrl(image.imageUrl)} alt={panel.composition} draggable={false} />
				{image.bubbleArea && panel.lines.length > 0 && (
					<BubbleLayer imageKey={key} lines={panel.lines} area={image.bubbleArea} bubbles={bubbles} onChange={setBubbles} onCommit={commitBubbles}
						readOnly={readOnly} speakingLineIndex={speakingLineIndex} />
				)}
			</div>
			{strip && width > 0 && (
				<CaptionStrip key={captions ? 'edited' : 'original'} lines={captions ?? defaultCaptions(panel)} fontPx={bubbleFontPx(width)} onChange={setCaptions}
					readOnly={readOnly} speakingLineIndex={speakingLineIndex} />
			)}
		</div>
	);
}
