import { useMemo } from 'react';
import { Link } from 'react-router-dom';
import { Icon } from '../art/Art';
import { useComics, useScenes } from '../api/hooks';
import { useBookContext } from '../components/BookLayout';
import { ComicThumb, comicTitle } from '../components/ComicThumb';
import { Empty, Loading, Note, Tag } from '../components/ui';
import { dateTime } from '../lib/format';
import { COMIC_STATUS, errorMessage } from '../lib/status';

export default function Comics() {
	const { book, readOnly } = useBookContext();
	const comics = useComics(book.id);
	const scenes = useScenes(book.id);
	const sceneById = useMemo(() => new Map((scenes.data ?? []).map((s) => [s.id, s])), [scenes.data]);

	const perScene = useMemo(() => {
		const counts = new Map<number, number>();
		for (const c of comics.data ?? []) if (c.sceneId) counts.set(c.sceneId, (counts.get(c.sceneId) ?? 0) + 1);
		return counts;
	}, [comics.data]);

	return (
		<>
			<div className="section-head">
				<div>
					<h1>Comics</h1>
					<p className="soft" style={{ margin: 0 }}>Newest first.</p>
				</div>
				{!readOnly && <Link className="btn btn--lamp" to=".."><Icon name="sparkle" />Make comic</Link>}
			</div>
			{comics.isPending && <Loading />}
			{comics.isError && <Note kind="bad" title="We can't load the comics">{errorMessage(comics.error)}</Note>}
			{comics.data?.length === 0 && (
				<Empty title="No comics yet" action={!readOnly && <Link className="btn btn--lamp" to=".."><Icon name="sparkle" />Make comic</Link>}>
					{readOnly ? 'None were made before this book was archived.' : 'Describe a moment, or pick a scene, and we turn it into a few panels.'}
				</Empty>
			)}
			<div className="grid" style={{ '--min': '260px' } as React.CSSProperties}>
				{(comics.data ?? []).map((c) => {
					const st = COMIC_STATUS[c.status];
					const scene = c.sceneId ? sceneById.get(c.sceneId) : undefined;
					return (
						<Link key={c.id} className="card card--link" to={String(c.id)} style={{ padding: 14 }}>
							<ComicThumb comic={c} />
							<h3 style={{ margin: '12px 0 6px' }}>{comicTitle(c, scene?.location?.name)}</h3>
							<div className="row" style={{ gap: 6 }}>
								<Tag className={st.tag}>{st.label}</Tag>
								{c.requestedPanelCount && <Tag>{c.requestedPanelCount} panels</Tag>}
								{c.sceneId && (perScene.get(c.sceneId) ?? 0) > 1 && <Tag icon="clock">{dateTime(c.createdAt)}</Tag>}
							</div>
							{c.status === 'FAILED' && c.errorMessage && <p className="soft small" style={{ margin: '8px 0 0' }}>{c.errorMessage}</p>}
						</Link>
					);
				})}
			</div>
		</>
	);
}
