import { useEffect, useMemo, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { Icon } from '../art/Art';
import { apiUrl } from '../api/client';
import {
	useCharacters, useCharacterState, useChooseVoice, useDeleteVoice, useEditPortrait, usePortraits, useRequestPortrait,
	useScenes,
} from '../api/hooks';
import type { Character, Observation, ObservationKind, Portrait } from '../api/types';
import { useBookContext } from '../components/BookLayout';
import { BeamWait, ConfirmSheet, Empty, ErrorLine, Lightbox, Loading, Note, Quote, Tag } from '../components/ui';
import { VoiceSample } from '../components/VoiceSample';
import { capitalize, categoryLabel, percentIn } from '../lib/format';
import { portraitSlots, slotAt, type PortraitSlot } from '../lib/portraits';
import { errorMessage } from '../lib/status';

const KINDS: { kind: ObservationKind; title: string; icon: string }[] = [
	{ kind: 'APPEARANCE', title: 'Appearance', icon: 'face' },
	{ kind: 'CLOTHING', title: 'Clothing', icon: 'hanger' },
	{ kind: 'ROLE', title: 'Role', icon: 'hat' },
];

const isWorking = (p?: Portrait) => p?.status === 'PENDING' || p?.status === 'GENERATING';

function useDebounced<T>(value: T, ms: number): T {
	const [v, setV] = useState(value);
	useEffect(() => {
		const t = setTimeout(() => setV(value), ms);
		return () => clearTimeout(t);
	}, [value, ms]);
	return v;
}

function ObservationFlags({ o }: { o: Observation }) {
	return (
		<>
			{o.temporary && <Tag className="tag--temporary" icon="clock">This scene only</Tag>}
			{o.inferred && <Tag className="tag--inferred" icon="sparkle">Inferred</Tag>}
			{o.explicitChange && <Tag icon="refresh">Changes here</Tag>}
		</>
	);
}

/**
 * The character's voice: what it is and why it was chosen, a sample to hear, and asking the AI for another one.
 */
function VoiceCard({ character, bookId, readOnly }: { character: Character; bookId: number; readOnly: boolean }) {
	const choose = useChooseVoice(character.id, bookId);
	const remove = useDeleteVoice(character.id, bookId);
	const [wish, setWish] = useState('');
	const [confirmRemove, setConfirmRemove] = useState(false);
	const voice = character.voice;

	const send = () => {
		if (choose.isPending) return;
		choose.mutate(wish.trim() || undefined, { onSuccess: () => setWish('') });
	};

	return (
		<div className="card card--flat voice-card">
			<div className="voice-card__head">
				<span className="label voice-card__title"><Icon name="voice" />Voice</span>
				{voice && <VoiceSample url={voice.sampleUrl} name={character.canonicalName} />}
			</div>
			{voice ? (
				<>
					<p><b>{voice.name ?? 'Unnamed voice'}</b></p>
					{voice.description && <p className="soft small">{voice.description}</p>}
					{voice.reason && <p className="small"><Icon name="sparkle" /> {voice.reason}</p>}
					{voice.prompt && <p className="hint">Chosen for “{voice.prompt}”</p>}
					{!voice.reason && !readOnly && <p className="hint">From the default voices. Ask for another one to have it chosen from the book.</p>}
				</>
			) : (
				<p className="soft small">{readOnly ? 'No voice was chosen.' : 'No voice yet. One is chosen when a comic they speak in is voiced, or you can choose it now.'}</p>
			)}

			{!readOnly && <div className="field">
				<label className="label" htmlFor="voice-wish">{voice ? 'Find another voice' : 'Choose a voice'}</label>
				<input className="input" id="voice-wish" maxLength={500} placeholder="Older, raspy, Scottish accent" value={wish}
					disabled={choose.isPending}
					onChange={(e) => setWish(e.target.value)} onKeyDown={(e) => { if (e.key === 'Enter') send(); }} />
				<span className="hint">Optional. Without it, the voice is chosen from what the book says.</span>
				<div className="voice-card__actions">
					<div className="row" style={{ gap: 6 }}>
						{voice && (
							<button className="btn btn--sm btn--ghost" onClick={() => setConfirmRemove(true)} disabled={choose.isPending || remove.isPending}>
								<Icon name="trash" />Remove
							</button>
						)}
						<button className="btn btn--sm" onClick={send} disabled={choose.isPending}>
							<Icon name="sparkle" />{choose.isPending ? 'Choosing…' : voice ? 'Find another voice' : 'Choose voice'}
						</button>
					</div>
				</div>
				{choose.isPending && <Note icon="voice" title="Choosing a voice…">Searching the voice library. This takes up to a minute.</Note>}
				{choose.isError && <ErrorLine>{errorMessage(choose.error)}</ErrorLine>}
				{remove.isError && <ErrorLine>{errorMessage(remove.error)}</ErrorLine>}
			</div>}

			<ConfirmSheet
				open={confirmRemove}
				title="Remove this voice?"
				confirmLabel="Remove voice"
				busy={remove.isPending}
				onConfirm={() => remove.mutate(undefined, { onSuccess: () => setConfirmRemove(false) })}
				onClose={() => setConfirmRemove(false)}
			>
				<p>Their lines in voiced comics go out of date. The next time a comic is voiced, a new voice is chosen for them.</p>
			</ConfirmSheet>
		</div>
	);
}

function slotLabel(slot: PortraitSlot, index: number): string {
	return slot.storyOffset === 0 ? 'Base' : `Look ${index}`;
}

export default function CharacterPage() {
	const { book, readOnly } = useBookContext();
	const characterId = Number(useParams().characterId);
	const characters = useCharacters(book.id);
	const scenes = useScenes(book.id);
	// The first portraits are still being drawn: we don't know yet whether this character gets one.
	const drawingInitial = book.status === 'GENERATING_CHARACTERS';
	const portraits = usePortraits(characterId, drawingInitial);
	const request = useRequestPortrait(characterId, book.id);
	const edit = useEditPortrait(characterId, book.id);

	const [offset, setOffset] = useState(0);
	const [pinnedSlot, setPinnedSlot] = useState<number | null>(null);
	const [pickedVersion, setPickedVersion] = useState<number | null>(null);
	const [prompt, setPrompt] = useState('');
	const [zoomed, setZoomed] = useState<string | null>(null);
	const stateOffset = useDebounced(offset, 350);
	const state = useCharacterState(characterId, stateOffset);

	const character = characters.data?.find((c) => c.id === characterId);
	const slots = useMemo(() => portraitSlots(portraits.data ?? []), [portraits.data]);
	const slot = pinnedSlot !== null ? slots.find((s) => s.storyOffset === pinnedSlot) : slotAt(slots, offset);
	const shown = slot?.versions.find((v) => v.id === pickedVersion && v.status === 'READY') ?? slot?.shown;
	const looks = slots.filter((s) => s.storyOffset > 0);
	// Until the base is drawn, any request would queue one; wait for the first portraits instead.
	const waitForInitial = drawingInitial && !slots.some((s) => s.storyOffset === 0 && s.shown);

	const { inScenes, speaks } = useMemo(() => {
		let inScenes = 0;
		let speaks = 0;
		for (const s of scenes.data ?? []) {
			const c = s.characters.find((x) => x.characterId === characterId);
			if (c) { inScenes++; if (c.speaks) speaks++; }
		}
		return { inScenes, speaks };
	}, [scenes.data, characterId]);

	if (characters.isPending) return <Loading />;
	if (!character) return <Empty title="We can't find this character" action={<Link className="btn" to="../cast">Back to the cast</Link>} />;

	const moveTo = (n: number) => {
		setOffset(n);
		setPinnedSlot(null);
		setPickedVersion(null);
	};
	const drawHere = () =>
		request.mutate(offset > 0 ? offset : undefined, {
			onSuccess: (p) => { setPinnedSlot(p.storyOffset); setPickedVersion(null); },
		});
	const retry = (s: PortraitSlot) => request.mutate(s.storyOffset > 0 ? s.storyOffset : undefined);
	const sendEdit = () => {
		if (!shown || !prompt.trim()) return;
		edit.mutate({ portraitId: shown.id, prompt: prompt.trim() }, { onSuccess: () => { setPrompt(''); setPickedVersion(null); } });
	};

	const latest = slot?.latest;
	const drawingNewer = latest && isWorking(latest) && (!shown || latest.version > shown.version);
	const nextVersion = (slot?.versions.length ?? 0) + 1;
	const pct = book.charCount ? (offset / book.charCount) * 100 : 0;

	return (
		<div className="split">
			<div className="char-hero">
				<figure className="postcard">
					{shown?.imageUrl ? (
						<img className="zoomable" src={apiUrl(shown.imageUrl)} alt={`Portrait of ${character.canonicalName}`} onClick={() => setZoomed(apiUrl(shown.imageUrl!))} />
					) : (
						<BeamWait ratio="3/4" still={!isWorking(latest) && !waitForInitial}>
							{isWorking(latest) ? 'Drawing…' : waitForInitial ? 'Drawing the cast…' : latest?.status === 'FAILED' ? 'No picture' : 'No portrait yet'}
						</BeamWait>
					)}
					<figcaption>
						{character.canonicalName}
						<small>
							{slot ? `${slotLabel(slot, looks.indexOf(slot) + 1)} portrait` : 'Not drawn yet'}
							{shown && slot ? ` · version ${shown.version} of ${slot.versions.length}` : ''}
						</small>
					</figcaption>
				</figure>
				{shown?.invented && (
					<div className="row" style={{ justifyContent: 'center' }}>
						<Tag className="tag--invented" icon="sparkle" title="The book never describes the looks; they were inferred from clothing and role.">Imagined</Tag>
					</div>
				)}

				{slot && slot.versions.filter((v) => v.status === 'READY').length > 1 && (
					<div className="versions" role="group" aria-label="Versions">
						{slot.versions.filter((v) => v.status === 'READY').map((v) => (
							<button key={v.id} aria-pressed={v.id === shown?.id} aria-label={`Version ${v.version}`} title={v.userPrompt ?? `Version ${v.version}`} onClick={() => setPickedVersion(v.id)}>
								<img src={apiUrl(v.imageUrl!)} alt="" />
							</button>
						))}
					</div>
				)}

				{drawingNewer && <Note icon="brush" title={`Drawing version ${latest.version}…`}>{latest.userPrompt ? `“${latest.userPrompt}”` : 'This takes a few dozen seconds.'}</Note>}
				{latest?.status === 'FAILED' && (!shown || latest.version > shown.version) && (
					<Note kind="bad" title="No picture this time" action={!readOnly && <button className="btn btn--sm" onClick={() => slot && retry(slot)} disabled={request.isPending}>Try again</button>}>
						{latest.errorMessage ?? 'The drawing failed.'}
					</Note>
				)}

				<div className="card card--flat">
					<span className="label">Point in the story</span>
					<div className="storyline">
						{slots.map((s, i) => (
							<button key={s.storyOffset} type="button" className="storyline__mark" style={{ left: `${(s.storyOffset / Math.max(1, book.charCount)) * 100}%` }} onClick={() => moveTo(s.storyOffset)}>
								{slotLabel(s, i + (slots[0]?.storyOffset === 0 ? 0 : 1))}
							</button>
						))}
						<label className="vh" htmlFor="sl">Point in the story</label>
						<input id="sl" type="range" min={0} max={book.charCount} step={Math.max(1, Math.round(book.charCount / 400))} value={offset}
							style={{ '--p': `${pct}%` } as React.CSSProperties}
							onChange={(e) => moveTo(Number(e.target.value))} />
						<div className="storyline__ends"><span>Beginning</span><span>{Math.round(pct)}% in</span><span>End</span></div>
					</div>
					{!readOnly && <div className="row" style={{ marginTop: 10 }}>
						<button className="btn btn--sm" onClick={drawHere} disabled={request.isPending || waitForInitial}>
							<Icon name="brush" />{slots.length === 0 ? 'Draw portrait' : 'Show this point'}
						</button>
						{request.isError && <ErrorLine>{errorMessage(request.error, 'portrait')}</ErrorLine>}
					</div>}
					<p className="hint" style={{ margin: '8px 0 0' }}>
						{readOnly ? 'Shows the portrait drawn for this point.' : waitForInitial
							? "The main characters are being drawn first. You can ask for this portrait once they're done."
							: 'Shows the look at this point. A new look is drawn from the base portrait, so the face stays the same.'}
					</p>
				</div>

				{state.data && (
					<div className="card card--flat at-point">
						<span className="label">At {Math.round((stateOffset / Math.max(1, book.charCount)) * 100)}% of the story</span>
						{[...state.data.appearance, ...state.data.clothing, ...state.data.role].length === 0 ? (
							<p className="soft small" style={{ margin: 0 }}>Nothing described yet at this point.</p>
						) : (
							<dl>
								{[...state.data.appearance, ...state.data.clothing, ...state.data.role].map((o) => (
									<div key={o.id}><dt>{categoryLabel(o.category)}</dt><dd>{o.description}</dd></div>
								))}
							</dl>
						)}
					</div>
				)}

				{shown && !readOnly && (
					<div className="field">
						<label className="label" htmlFor="edit">Change the look</label>
						<input className="input" id="edit" maxLength={500} placeholder="Give them a straw hat" value={prompt}
							onChange={(e) => setPrompt(e.target.value)} onKeyDown={(e) => { if (e.key === 'Enter') sendEdit(); }} />
						<div className="field__foot">
							<span className="hint">Edits this portrait into version {nextVersion}.</span>
							<button className="btn btn--sm" onClick={sendEdit} disabled={!prompt.trim() || edit.isPending}><Icon name="brush" />Draw version {nextVersion}</button>
						</div>
						{edit.isError && <ErrorLine>{errorMessage(edit.error, 'edit')}</ErrorLine>}
					</div>
				)}

				<VoiceCard character={character} bookId={book.id} readOnly={readOnly} />
			</div>

			<div>
				<h1 style={{ marginBottom: 6 }}>{character.canonicalName}</h1>
				{character.aliases.length > 0 && (
					<div className="row" style={{ gap: 6 }}>{character.aliases.map((a) => <Tag key={a}>{a}</Tag>)}</div>
				)}
				<div className="facts">
					{character.sex !== 'UNDEFINED' && <span><b>{capitalize(character.sex)}</b></span>}
					<span>In <b>{inScenes}</b> scenes</span>
					<span>Speaks in <b>{speaks}</b></span>
					{percentIn(character.firstOffset, book.charCount) && <span>First seen <b>{percentIn(character.firstOffset, book.charCount)}</b></span>}
				</div>
				<div className="evidence">
					{KINDS.map(({ kind, title, icon }) => {
						const rows = character.observations.filter((o) => o.kind === kind);
						if (!rows.length) return null;
						return (
							<section key={kind}>
								<h2><Icon name={icon} />{title}</h2>
								{rows.map((o) => (
									<div className="obs" key={o.id}>
										<div className="obs__head">
											<span className="obs__cat">{categoryLabel(o.category)}</span>
											<b>{o.description}</b>
											<ObservationFlags o={o} />
										</div>
										<Quote cite={o.startOffset != null ? (
											<button type="button" className="linkish" onClick={() => moveTo(o.startOffset!)}>{percentIn(o.startOffset, book.charCount)} · show here</button>
										) : undefined}>
											“<mark>{o.quote}</mark>”
										</Quote>
									</div>
								))}
							</section>
						);
					})}
					{character.observations.length === 0 && <p className="soft">The book says nothing about how they look.</p>}
				</div>
			</div>
			<Lightbox src={zoomed} alt={`Portrait of ${character.canonicalName}`} onClose={() => setZoomed(null)} />
		</div>
	);
}
