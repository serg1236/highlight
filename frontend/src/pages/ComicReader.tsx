import { useCallback, useEffect, useMemo, useReducer, useRef, useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { Icon } from '../art/Art';
import { apiUrl } from '../api/client';
import {
	isComicWorking, useCharacters, useComic, useDeleteComic, useGiveVoice, useLetteringSaver, useNarration, useRedrawPanel, useScenes,
} from '../api/hooks';
import { currentPanelImage, type Narration, type Panel, type PanelImage } from '../api/types';
import type { Bubble } from '../comic/bubbleModel';
import { ComicPanel, defaultCaptions, imageKey } from '../comic/ComicPanel';
import { downloadBlob, renderComic, type CaptionLine, type ExportPanel } from '../comic/exportComic';
import { savedBubbles, savedCaptions, toSavedBubble, toSavedCaption } from '../comic/lettering';
import { narrationTimeline } from '../comic/narrationTimeline';
import { useNarrationPlayer, type NarrationPlayer } from '../comic/useNarrationPlayer';
import { useBookContext } from '../components/BookLayout';
import { comicTitle } from '../components/ComicThumb';
import { CreateAnotherSheet } from '../components/CreateAnotherSheet';
import { SceneAlternatives } from '../components/SceneAlternatives';
import { BeamWait, ConfirmSheet, Empty, ErrorLine, Loading, Note, Porthole, Quote, Tag, useToast } from '../components/ui';
import { fileSafe, percentIn } from '../lib/format';
import { COMIC_STATUS, errorMessage } from '../lib/status';

/*
 * Lettering of this visit, by image key. It wins over the lettering saved on the server (`PanelImage.bubbles` and
 * `captions`), which is what an image shows until the reader changes it. Finished changes are saved as they happen.
 */
interface Lettering {
	bubbles: Record<string, Bubble[]>;
	/** Image keys whose bubbles the reader changed (as opposed to the first automatic layout). */
	touched: Record<string, true>;
	captions: Record<string, CaptionLine[]>;
}
type LetteringAction =
	| { type: 'bubbles'; key: string; bubbles: Bubble[]; initial?: boolean }
	| { type: 'captions'; key: string; lines: CaptionLine[] }
	| { type: 'reset'; key: string };

function lettering(state: Lettering, a: LetteringAction): Lettering {
	switch (a.type) {
		case 'bubbles':
			return {
				...state,
				bubbles: { ...state.bubbles, [a.key]: a.bubbles },
				touched: a.initial ? state.touched : { ...state.touched, [a.key]: true },
			};
		case 'captions':
			return { ...state, captions: { ...state.captions, [a.key]: a.lines } };
		case 'reset': {
			const bubbles = { ...state.bubbles };
			const touched = { ...state.touched };
			const captions = { ...state.captions };
			delete bubbles[a.key];
			delete touched[a.key];
			delete captions[a.key];
			return { bubbles, touched, captions };
		}
	}
}

/** What an image shows: this visit's lettering, else the saved one; undefined means lay it out from scratch. */
const bubblesOf = (letters: Lettering, img: PanelImage, panel: Panel) =>
	letters.bubbles[imageKey(img)] ?? savedBubbles(img, panel, imageKey(img));

const captionsOf = (letters: Lettering, img: PanelImage, panel: Panel) =>
	letters.captions[imageKey(img)] ?? savedCaptions(img, panel);

const SHOT: Record<Panel['shot'], string> = {
	ESTABLISHING: 'Establishing', WIDE: 'Wide', MEDIUM: 'Medium', CLOSE_UP: 'Close-up', OVER_THE_SHOULDER: 'Over the shoulder',
};

function PanelMeta({ panel, comicId, canRedraw, portraits, charCount, onReset, canReset }: {
	panel: Panel; comicId: number; canRedraw: boolean; portraits: Map<number, number | null>; charCount: number; onReset: () => void; canReset: boolean;
}) {
	const redraw = useRedrawPanel(comicId);
	const [open, setOpen] = useState(false);
	const [prompt, setPrompt] = useState('');
	const current = currentPanelImage(panel);
	const latest = panel.images[panel.images.length - 1];
	const drawingNewer = latest && (latest.status === 'PENDING' || latest.status === 'GENERATING') && latest.id !== current?.id;
	const failedNewer = latest?.status === 'FAILED' && current && latest.version > current.version;

	const send = () =>
		redraw.mutate({ panelId: panel.id, prompt: prompt.trim() || undefined }, { onSuccess: () => { setOpen(false); setPrompt(''); } });

	return (
		<figcaption className="panel-meta">
			{[...panel.lines].sort((a, b) => a.lineIndex - b.lineIndex).map((l) => (
				<div className="line" key={l.lineIndex}>
					<Porthole name={l.speakerName ?? '?'} portraitId={l.speakerCharacterId ? portraits.get(l.speakerCharacterId) : null} size={30} />
					<span>{l.speakerName && <b>{l.speakerName} </b>}<q>{l.text}</q></span>
				</div>
			))}
			{panel.sourceQuote && (
				<details>
					<summary><Icon name="quote" />&nbsp;From the book</summary>
					<Quote cite={percentIn(panel.sourceStart, charCount) ?? undefined}>“<mark>{panel.sourceQuote}</mark>”</Quote>
				</details>
			)}
			<div className="panel-actions">
				<Tag>{SHOT[panel.shot]}</Tag>
				{current && <Tag icon="layers">v{current.version}</Tag>}
				{current?.reviewScore != null && <Tag className={current.reviewScore >= 80 ? 'tag--ok' : 'tag--warn'} title="Automatic quality review">Review {current.reviewScore}</Tag>}
				{drawingNewer && <Tag className="tag--info" icon="brush">Drawing v{latest.version}</Tag>}
				{failedNewer && <Tag className="tag--bad" title={latest.errorMessage ?? undefined}>v{latest.version} failed</Tag>}
				<span style={{ marginLeft: 'auto' }} className="row">
					{canReset && <button className="btn btn--ghost btn--sm" onClick={onReset} title="Put the words and bubbles back as they came"><Icon name="refresh" />Reset</button>}
					{canRedraw && <button className="btn btn--ghost btn--sm" aria-expanded={open} onClick={() => setOpen((o) => !o)}><Icon name="brush" />Draw again</button>}
				</span>
			</div>
			{open && (
				<div className="field redraw">
					<label className="vh" htmlFor={`rd-${panel.id}`}>What to change</label>
					<input id={`rd-${panel.id}`} className="input" maxLength={500} placeholder="Optional: what to change, like ‘make it rain’" value={prompt}
						onChange={(e) => setPrompt(e.target.value)} onKeyDown={(e) => { if (e.key === 'Enter') send(); }} />
					<div className="field__foot">
						<span className="hint">Draws version {(latest?.version ?? 0) + 1}. Your bubbles start fresh on it.</span>
						<button className="btn btn--sm btn--primary" onClick={send} disabled={redraw.isPending}>{redraw.isPending ? 'Starting…' : 'Draw'}</button>
					</div>
					{redraw.isError && <ErrorLine>{errorMessage(redraw.error, 'panel')}</ErrorLine>}
				</div>
			)}
		</figcaption>
	);
}

/**
 * Voices the comic on request and starts playback: "Give them voice" while clips are missing, out of date or failed,
 * "Choosing voices…" while characters without a voice get one, "Learning to speak…" while clips are generated,
 * "Let them speak" once there is something to play.
 */
function VoiceControls({ narration, loadError, giving, giveError, readOnly, onGive, onSpeak }: {
	narration: Narration | undefined; loadError: unknown; giving: boolean; giveError: unknown; readOnly: boolean; onGive: () => void; onSpeak: () => void;
}) {
	const status = narration?.status;
	const total = narration?.segments.length ?? 0;
	const done = narration?.segments.filter((s) => s.status === 'READY').length ?? 0;
	const failed = narration?.segments.filter((s) => s.status === 'FAILED').length ?? 0;
	const casting = status === 'CASTING';
	const learning = giving || casting || status === 'GENERATING';
	const canGive = !readOnly && !learning && (status === 'NONE' || status === 'OUTDATED' || status === 'FAILED');
	const canSpeak = !learning && (status === 'READY' || status === 'OUTDATED' || (status === 'FAILED' && done > 0));
	return (
		<>
			{learning && (
				<button className="btn btn--sm" disabled aria-live="polite">
					<Icon name="bubble" />{casting ? 'Choosing voices…' : <>Learning to speak…{total > 0 && <span className="hint">&nbsp;{done} of {total}</span>}</>}
				</button>
			)}
			{canGive && (
				<button className="btn btn--sm" onClick={onGive} title="Generate voices for the narrator and every line">
					<Icon name="bubble" />Give them voice
				</button>
			)}
			{canSpeak && (
				<button className="btn btn--sm btn--lamp" onClick={onSpeak} title="Read the comic aloud">
					<Icon name="play" />Let them speak
				</button>
			)}
			{!readOnly && !narration && !loadError && !learning && (
				<button className="btn btn--sm" disabled><Icon name="bubble" />Give them voice</button>
			)}
			{status === 'FAILED' && failed > 0 && !readOnly && (
				<ErrorLine>{failed === 1 ? 'One line' : `${failed} lines`} couldn't be voiced. Give them voice again to retry.</ErrorLine>
			)}
			{!!giveError && <ErrorLine>{errorMessage(giveError)}</ErrorLine>}
			{!!loadError && <ErrorLine>{errorMessage(loadError)}</ErrorLine>}
		</>
	);
}

function PlayerBar({ player, panelNumber, panelCount }: { player: NarrationPlayer; panelNumber: number; panelCount: number }) {
	return (
		<div className="player-bar" role="group" aria-label="Reading aloud">
			{player.status === 'paused' ? (
				<button className="btn btn--sm btn--lamp" onClick={player.resume}><Icon name="play" />Resume</button>
			) : (
				<button className="btn btn--sm btn--lamp" onClick={player.pause}><Icon name="pause" />Pause</button>
			)}
			<button className="btn btn--sm btn--ghost" onClick={player.stop}><Icon name="stop" />Stop</button>
			<span className="hint" aria-live="polite">{panelNumber > 0 ? `Panel ${panelNumber} of ${panelCount}` : 'Starting…'}</span>
		</div>
	);
}

/** The narrator's passage, shown under its panel while the comic is read aloud; glows while it is spoken. */
function PanelNarration({ text, speaking }: { text: string; speaking: boolean }) {
	return <figcaption className={`panel-narration${speaking ? ' is-speaking' : ''}`}>{text}</figcaption>;
}

const prefersReducedMotion = () => typeof window !== 'undefined' && window.matchMedia('(prefers-reduced-motion: reduce)').matches;

export default function ComicReader() {
	const { book, readOnly } = useBookContext();
	const comicId = Number(useParams().comicId);
	const comicQ = useComic(comicId);
	const scenes = useScenes(book.id);
	const characters = useCharacters(book.id);
	const del = useDeleteComic(book.id);
	const navigate = useNavigate();
	const [confirm, setConfirm] = useState(false);
	const [another, setAnother] = useState(false);
	const [exporting, setExporting] = useState(false);
	const [toast, showToast] = useToast();
	const [letters, dispatch] = useReducer(lettering, { bubbles: {}, touched: {}, captions: {} });
	const fontFractions = useRef(new Map<number, number>());

	const save = useLetteringSaver(comicId, () => showToast("We couldn't save your lettering. Your next change tries again.", 'bad'));
	const onBubbles = useCallback((img: PanelImage, bubbles: Bubble[], initial?: boolean) => dispatch({ type: 'bubbles', key: imageKey(img), bubbles, initial }), []);
	const onCommitBubbles = useCallback((img: PanelImage, bubbles: Bubble[]) => save(img.id, { kind: 'bubbles', bubbles: bubbles.map(toSavedBubble) }), [save]);
	const onCaptions = useCallback((img: PanelImage, lines: CaptionLine[]) => {
		dispatch({ type: 'captions', key: imageKey(img), lines });
		save(img.id, { kind: 'captions', captions: lines.map(toSavedCaption) });
	}, [save]);
	const onReset = useCallback((img: PanelImage) => {
		dispatch({ type: 'reset', key: imageKey(img) });
		save(img.id, { kind: 'reset' });
	}, [save]);
	const onFontFraction = useCallback((panelId: number, f: number) => { fontFractions.current.set(panelId, f); }, []);

	const comic = comicQ.data;
	const portraits = useMemo(() => new Map((characters.data ?? []).map((c) => [c.id, c.portraitId])), [characters.data]);
	const scene = comic?.sceneId ? scenes.data?.find((s) => s.id === comic.sceneId) : undefined;
	const panels = useMemo(() => [...(comic?.panels ?? [])].sort((a, b) => a.panelIndex - b.panelIndex), [comic?.panels]);

	const qc = useQueryClient();
	const narrationQ = useNarration(comicId, comic?.status === 'READY');
	const giveVoice = useGiveVoice(comicId);
	const [preview, setPreview] = useState(false);
	const timeline = useMemo(() => (narrationQ.data ? narrationTimeline(panels, narrationQ.data.segments) : []), [panels, narrationQ.data]);
	const player = useNarrationPlayer(timeline, () => setPreview(false));
	const figures = useRef(new Map<number, HTMLElement>());
	const activePanelId = player.step?.panelId;
	const speakingLineIndex = player.step?.kind === 'clip' ? player.step.lineIndex : null;
	const narratorSpeaking = player.step?.kind === 'clip' && player.step.lineIndex === null;
	// A panel drawn again shows new words, so the narration is checked again whenever the images shown change.
	const shownImages = panels.map((p) => currentPanelImage(p)?.id ?? 0).join(',');
	useEffect(() => {
		void qc.invalidateQueries({ queryKey: ['narration', comicId] });
	}, [qc, comicId, shownImages]);
	useEffect(() => {
		if (activePanelId === undefined) return;
		figures.current.get(activePanelId)?.scrollIntoView({ block: 'center', behavior: prefersReducedMotion() ? 'auto' : 'smooth' });
	}, [activePanelId]);
	const speak = () => {
		setPreview(true);
		player.play();
	};
	const stopPreview = () => {
		player.stop();
		setPreview(false);
	};

	if (comicQ.isPending) return <Loading />;
	if (comicQ.isError || !comic) {
		return <Empty title="We can't find this comic" state="failed" action={<Link className="btn" to=".." relative="path">All comics</Link>}>{errorMessage(comicQ.error)}</Empty>;
	}

	const st = COMIC_STATUS[comic.status];
	const title = comicTitle(comic, scene?.location?.name);
	const working = isComicWorking(comic);
	const finished = comic.status === 'READY' || comic.status === 'FAILED';
	const drawnCount = panels.filter((p) => currentPanelImage(p)).length;

	const download = async () => {
		setExporting(true);
		try {
			const exportPanels: ExportPanel[] = panels.map((p) => {
				const img = currentPanelImage(p);
				const fontFraction = fontFractions.current.get(p.id) ?? 0.042;
				return {
					aspect: p.aspect,
					imageUrl: img?.imageUrl ? new URL(apiUrl(img.imageUrl), location.href).href : null,
					bubbles: img?.bubbleArea ? bubblesOf(letters, img, p) ?? [] : [],
					captions: img && !img.bubbleArea && p.lines.length ? captionsOf(letters, img, p) ?? defaultCaptions(p) : null,
					fontFraction,
				};
			});
			const blob = await renderComic(
				{ title, subtitle: [book.title, book.author].filter(Boolean).join(' · ') },
				exportPanels,
			);
			downloadBlob(blob, `${fileSafe(book.title)}-${fileSafe(title)}.png`);
		} catch (e) {
			showToast(e instanceof Error ? `We couldn't make the image: ${e.message}` : "We couldn't make the image.", 'bad');
		} finally {
			setExporting(false);
		}
	};

	return (
		<>
			<div className="comic-head">
				<div className="row between">
					<h1 style={{ margin: 0 }}>{title}</h1>
					<div className="row">
						{comic.status === 'READY' && drawnCount > 0 && !preview && (
							<VoiceControls narration={narrationQ.data} loadError={narrationQ.error} giving={giveVoice.isPending}
								giveError={giveVoice.error} readOnly={readOnly} onGive={() => giveVoice.mutate()} onSpeak={speak} />
						)}
						<button className="btn btn--sm btn--lamp" onClick={download} disabled={exporting || drawnCount === 0}>
							<Icon name="download" />{exporting ? 'Making the image…' : 'Download'}
						</button>
						{finished && scene?.startOffset != null && !preview && !readOnly && (
							<button className="btn btn--sm" onClick={() => setAnother(true)} title="Draw one more comic of this scene">
								<Icon name="plus" />Create another
							</button>
						)}
						{!readOnly && <button className="btn btn--sm btn--danger" onClick={() => setConfirm(true)}><Icon name="trash" /><span>Delete</span></button>}
					</div>
				</div>
				<div className="row" style={{ gap: 6 }}>
					<Tag className={st.tag} icon={comic.status === 'READY' ? 'check' : undefined}>{st.label}</Tag>
					{panels.length > 0 && <Tag>{panels.length} panels</Tag>}
					{scene && <Link to="../../scenes" relative="path" className="small">Scene {scene.sceneIndex + 1}{percentIn(scene.startOffset, book.charCount) ? ` · ${percentIn(scene.startOffset, book.charCount)}` : ''}</Link>}
				</div>
				{comic.selectionReason && <p className="why" style={{ margin: 0 }}>{comic.selectionReason}</p>}
				{!readOnly && <SceneAlternatives comic={comic} charCount={book.charCount} />}
				{working && (finished ? (
					<Note icon="brush" title="Drawing a panel again">The new version shows up here when it is ready.</Note>
				) : (
					<Note icon="brush" title={comic.status === 'DRAWING_PANELS' ? `Drawing panels · ${drawnCount} of ${panels.length} done` : st.label}>{st.help}</Note>
				))}
				{comic.status === 'FAILED' && <Note kind="bad" title={st.label}>{comic.errorMessage ?? st.help}{!readOnly && ' You can draw single panels again below, or delete this comic and make a new one.'}</Note>}
				{comic.status === 'READY' && drawnCount > 0 && !preview && !readOnly && <p className="hint" style={{ margin: 0 }}>{st.help} Your changes to the words and bubbles are saved.</p>}
				{preview && (
					<PlayerBar player={{ ...player, stop: stopPreview }} panelCount={panels.length}
						panelNumber={panels.findIndex((p) => p.id === activePanelId) + 1} />
				)}
			</div>

			<div className={`comic${preview ? ' is-playing' : ''}`}>
				{panels.length === 0 && Array.from({ length: comic.requestedPanelCount ?? 4 }, (_, i) => (
					<figure key={i} style={{ margin: 0 }}>
						<BeamWait ratio="4/3" still={!working}>{working ? st.label : 'No panels'}</BeamWait>
					</figure>
				))}
				{panels.map((p) => {
					const img = currentPanelImage(p);
					const key = img ? imageKey(img) : undefined;
					const edited = !!img && !!key && (!!letters.touched[key] || !!letters.captions[key] || img.bubbles != null || img.captions != null);
					return (
						<figure
							key={p.id}
							ref={(el) => { if (el) figures.current.set(p.id, el); else figures.current.delete(p.id); }}
							className={`is-${p.aspect.toLowerCase()}${preview && activePanelId === p.id ? ' is-active' : ''}`}
							style={{ margin: 0 }}
						>
							<ComicPanel
								panel={p}
								image={img}
								bubbles={img ? bubblesOf(letters, img, p) : undefined}
								captions={img ? captionsOf(letters, img, p) : undefined}
								onBubbles={onBubbles}
								onCommitBubbles={onCommitBubbles}
								onCaptions={onCaptions}
								onFontFraction={onFontFraction}
								readOnly={preview || readOnly}
								speakingLineIndex={preview && activePanelId === p.id ? speakingLineIndex : null}
							/>
							{preview && p.narration && <PanelNarration text={p.narration} speaking={narratorSpeaking && activePanelId === p.id} />}
							{!preview && <PanelMeta
								panel={p}
								comicId={comic.id}
								canRedraw={finished && !readOnly}
								portraits={portraits}
								charCount={book.charCount}
								canReset={!!edited && !readOnly}
								onReset={() => img && onReset(img)}
							/>}
						</figure>
					);
				})}
			</div>

			{another && scene && (
				<CreateAnotherSheet
					bookId={book.id}
					sceneId={scene.id}
					initialPrompt={comic.userPrompt}
					initialPanelCount={comic.requestedPanelCount}
					onCreated={(id) => { setAnother(false); navigate(`../${id}`, { relative: 'path' }); }}
					onClose={() => setAnother(false)}
				/>
			)}
			<ConfirmSheet
				open={confirm}
				title="Delete this comic?"
				confirmLabel="Delete comic"
				busy={del.isPending}
				onClose={() => setConfirm(false)}
				onConfirm={() => del.mutate(comic.id, { onSuccess: () => navigate('..', { relative: 'path' }) })}
			>
				<p>The panels and their images are removed. This can't be undone.</p>
				{del.isError && <ErrorLine>{errorMessage(del.error)}</ErrorLine>}
			</ConfirmSheet>
			{toast}
		</>
	);
}
