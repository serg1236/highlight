import { useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import { Icon } from '../art/Art';
import { apiUrl } from '../api/client';
import { useCharacters, useScenes } from '../api/hooks';
import { useBookContext } from '../components/BookLayout';
import { BeamWait, Lightbox, Loading, Note } from '../components/ui';
import { VoiceSample } from '../components/VoiceSample';
import { errorMessage } from '../lib/status';

export default function Cast() {
	const { book, readOnly } = useBookContext();
	const characters = useCharacters(book.id);
	const scenes = useScenes(book.id);
	const [q, setQ] = useState('');
	const [zoomed, setZoomed] = useState<{ src: string; alt: string } | null>(null);
	// The first portraits are still being drawn: we don't know yet who gets one, so faceless cards wait.
	const drawingInitial = book.status === 'GENERATING_CHARACTERS';

	const sceneCount = useMemo(() => {
		const m = new Map<number, number>();
		for (const s of scenes.data ?? []) for (const c of s.characters) m.set(c.characterId, (m.get(c.characterId) ?? 0) + 1);
		return m;
	}, [scenes.data]);

	const list = useMemo(() => {
		const needle = q.trim().toLowerCase();
		return (characters.data ?? [])
			.filter((c) => !needle || [c.canonicalName, ...c.aliases].some((n) => n.toLowerCase().includes(needle)))
			.sort((a, b) => (sceneCount.get(b.id) ?? 0) - (sceneCount.get(a.id) ?? 0));
	}, [characters.data, q, sceneCount]);

	return (
		<>
			<div className="section-head">
				<div>
					<h1>Cast</h1>
					<p className="soft" style={{ margin: 0 }}>{characters.data?.length ?? 0} people, ordered by how often they appear.</p>
				</div>
				<div className="field search" style={{ width: 'min(280px,100%)' }}>
					<label className="vh" htmlFor="cq">Search cast</label>
					<Icon name="spyglass" />
					<input id="cq" className="input" placeholder="Name or alias" value={q} onChange={(e) => setQ(e.target.value)} />
				</div>
			</div>
			{drawingInitial && (
				<div style={{ marginBottom: 'var(--s5)' }}>
					<Note kind="warn" icon="brush" title="Drawing the first portraits">Faces appear as they are drawn. You can ask for the others once this is done.</Note>
				</div>
			)}
			{characters.isPending && <Loading />}
			{characters.isError && <Note kind="bad" title="We can't load the cast">{errorMessage(characters.error)}</Note>}
			<div className="grid" style={{ '--min': '160px', gap: '28px 20px' } as React.CSSProperties}>
				{list.map((c) => {
					const n = sceneCount.get(c.id) ?? 0;
					const alt = `Portrait of ${c.canonicalName}`;
					return (
						<Link key={c.id} to={String(c.id)} className="plain-link">
							<figure className="postcard">
								{c.portraitId ? (
									<img
										className="zoomable"
										src={apiUrl(`/api/portraits/${c.portraitId}/image`)}
										alt={alt}
										loading="lazy"
										onClick={(e) => {
											e.preventDefault();
											setZoomed({ src: e.currentTarget.src, alt });
										}}
									/>
								) : (
									<BeamWait ratio="3/4" still={!drawingInitial}>{drawingInitial ? 'Drawing…' : readOnly ? 'No portrait' : 'Portrait on request'}</BeamWait>
								)}
								<figcaption>
									{c.canonicalName}
									<small>{n} {n === 1 ? 'scene' : 'scenes'}</small>
									{c.voice && (
										<span className="voice-chip" title={c.voice.description ?? undefined}>
											<Icon name="voice" />
											<span className="voice-chip__name">{c.voice.name ?? 'Has a voice'}</span>
											<VoiceSample url={c.voice.sampleUrl} name={c.canonicalName} compact />
										</span>
									)}
								</figcaption>
							</figure>
						</Link>
					);
				})}
			</div>
			{characters.data && list.length === 0 && <p className="soft">Nobody by that name.</p>}
			<Lightbox src={zoomed?.src ?? null} alt={zoomed?.alt ?? ''} onClose={() => setZoomed(null)} />
		</>
	);
}
