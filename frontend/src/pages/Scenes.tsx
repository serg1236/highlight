import { useMemo, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { Icon } from '../art/Art';
import { useCharacters, useComics, useCreateComic, useScenes } from '../api/hooks';
import type { Scene } from '../api/types';
import { useBookContext } from '../components/BookLayout';
import { CreateAnotherSheet } from '../components/CreateAnotherSheet';
import { ErrorLine, Loading, Note, Porthole, Tag } from '../components/ui';
import { percentIn, TIME_OF_DAY } from '../lib/format';
import { errorMessage } from '../lib/status';

export function SceneTags({ scene }: { scene: Scene }) {
	const time = TIME_OF_DAY[scene.timeOfDay];
	return (
		<div className="row" style={{ gap: 6 }}>
			{scene.location && <Tag icon="place">{scene.location.name}</Tag>}
			{time && <Tag icon={time.icon}>{time.label}</Tag>}
			{scene.timelineShift && <Tag className="tag--inferred" icon="clock" title={scene.timelineNote ?? undefined}>{scene.timeMarker ?? 'Time jump'}</Tag>}
		</div>
	);
}

export function SceneCast({ scene, portraits }: { scene: Scene; portraits: Map<number, number | null> }) {
	return (
		<div className="row">
			{scene.characters.map((c) => (
				<Porthole key={c.characterId} name={c.name} portraitId={portraits.get(c.characterId)} speaks={c.speaks} />
			))}
		</div>
	);
}

export default function Scenes() {
	const { book, readOnly } = useBookContext();
	const [dialogOnly, setDialogOnly] = useState(false);
	const [q, setQ] = useState('');
	const scenes = useScenes(book.id, dialogOnly);
	const characters = useCharacters(book.id);
	const comics = useComics(book.id);
	const create = useCreateComic(book.id);
	const navigate = useNavigate();
	const [anotherOf, setAnotherOf] = useState<number | null>(null);
	const openComic = (comicId: number) => navigate(`../comics/${comicId}`, { relative: 'path' });
	const makeComic = (sceneId: number) =>
		create.mutate({ sceneId }, { onSuccess: (res) => openComic(res.comic.id) });

	const portraits = useMemo(() => new Map((characters.data ?? []).map((c) => [c.id, c.portraitId])), [characters.data]);
	const comicByScene = useMemo(() => {
		const m = new Map<number, number>();
		for (const c of comics.data ?? []) if (c.sceneId && c.status !== 'FAILED' && !m.has(c.sceneId)) m.set(c.sceneId, c.id);
		return m;
	}, [comics.data]);

	const list = useMemo(() => {
		const needle = q.trim().toLowerCase();
		if (!needle) return scenes.data ?? [];
		return (scenes.data ?? []).filter((s) =>
			[s.summary, s.location?.name ?? '', s.timeMarker ?? '', ...s.characters.map((c) => c.name)].join(' ').toLowerCase().includes(needle));
	}, [scenes.data, q]);

	return (
		<>
			<div className="section-head">
				<div>
					<h1>Scenes</h1>
					<p className="soft" style={{ margin: 0 }}>{scenes.data?.length ?? 0} scenes in reading order. A bubble on a portrait means they speak.</p>
				</div>
			</div>
			<div className="filters">
				<div className="field search">
					<label className="vh" htmlFor="sq">Search scenes</label>
					<Icon name="spyglass" />
					<input id="sq" className="input" placeholder="Search people, places, moments" value={q} onChange={(e) => setQ(e.target.value)} />
				</div>
				<label className="switch"><input type="checkbox" checked={dialogOnly} onChange={(e) => setDialogOnly(e.target.checked)} /> Only with dialog</label>
			</div>
			{scenes.isPending && <Loading />}
			{scenes.isError && <Note kind="bad" title="We can't load the scenes">{errorMessage(scenes.error)}</Note>}
			{create.isError && <ErrorLine>{errorMessage(create.error, 'comic')}</ErrorLine>}
			<div className="scene-list">
				{list.map((s) => {
					const comicId = comicByScene.get(s.id);
					const located = s.startOffset != null;
					return (
						<article key={s.id} className="card card--flat scene">
							<div className="scene__pos">
								{s.sceneIndex + 1}
								<small>{percentIn(s.startOffset, book.charCount) ?? 'not located'}</small>
							</div>
							<div>
								<p>{s.summary}</p>
								<SceneTags scene={s} />
								{s.characters.length > 0 && <div style={{ marginTop: 10 }}><SceneCast scene={s} portraits={portraits} /></div>}
							</div>
							{comicId ? (
								<div className="scene__actions">
									<Link className="btn btn--sm" to={`../comics/${comicId}`}>Open comic</Link>
									{located && !readOnly && <button className="btn btn--ghost btn--sm" onClick={() => setAnotherOf(s.id)}><Icon name="plus" />Create another</button>}
								</div>
							) : readOnly ? null : located ? (
								<button className="btn btn--sm" onClick={() => makeComic(s.id)} disabled={create.isPending}>
									{create.isPending && create.variables?.sceneId === s.id ? 'Starting…' : 'Make comic'}
								</button>
							) : (
								<span className="soft small" title="This scene could not be found in the text">No comic</span>
							)}
						</article>
					);
				})}
			</div>
			{anotherOf != null && (
				<CreateAnotherSheet bookId={book.id} sceneId={anotherOf} onCreated={openComic} onClose={() => setAnotherOf(null)} />
			)}
			{scenes.data && list.length === 0 && <p className="soft">No scene matches.</p>}
		</>
	);
}
