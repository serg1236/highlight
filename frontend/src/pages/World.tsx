import { useMemo } from 'react';
import { Icon } from '../art/Art';
import { useLocations, useScenes, useSetting } from '../api/hooks';
import { useBookContext } from '../components/BookLayout';
import { Loading, Note, Quote, Tag } from '../components/ui';
import { capitalize, percentIn } from '../lib/format';
import { errorMessage } from '../lib/status';

export default function World() {
	const { book } = useBookContext();
	const setting = useSetting(book.id);
	const locations = useLocations(book.id);
	const scenes = useScenes(book.id);

	const sceneCount = useMemo(() => {
		const m = new Map<number, number>();
		for (const s of scenes.data ?? []) if (s.location) m.set(s.location.id, (m.get(s.location.id) ?? 0) + 1);
		return m;
	}, [scenes.data]);

	const s = setting.data;
	const facts: [string, string | null][] = s
		? [['Region', s.region], ['Technology', s.technology], ['Clothing', s.clothingNorms], ['Architecture', s.architecture], ['Mood', s.visualMood]]
		: [];

	return (
		<>
			<h1>World</h1>
			{setting.isPending && <Loading />}
			{setting.isError && <Note kind="warn" title="No setting yet">{errorMessage(setting.error)}</Note>}
			{s && (
				<section className="card" style={{ marginBottom: 'var(--s6)' }}>
					<div className="card__kicker"><Icon name="world" />Setting · used in every image prompt</div>
					<h3>{s.period ?? s.genre ?? 'The world of the book'}</h3>
					<Quote cite={<span>Prompt line</span>}>{s.promptLine}</Quote>
					<div className="row" style={{ marginTop: 12 }}>
						{s.period && (
							<Tag className={s.periodSource === 'CITED' ? 'tag--ok' : 'tag--inferred'} icon={s.periodSource === 'CITED' ? 'check' : 'sparkle'}>
								{s.periodSource === 'CITED' ? 'Period cited' : 'Period inferred'}
							</Tag>
						)}
						<Tag>{capitalize(s.realism)}</Tag>
						{s.genre && <Tag>{s.genre}</Tag>}
					</div>
					<dl className="world-facts">
						{facts.filter(([, v]) => v).map(([k, v]) => <div key={k}><dt>{k}</dt><dd>{v}</dd></div>)}
					</dl>
					{s.clues.length > 0 && (
						<details className="adv">
							<summary>Clues from the book ({s.clues.length})</summary>
							<div className="stack">
								{s.clues.map((c) => (
									<div key={c.id} className="obs">
										<div className="obs__head"><span className="obs__cat">{capitalize(c.category)}</span><b>{c.description}</b></div>
										<Quote cite={percentIn(c.startOffset, book.charCount) ?? undefined}>“<mark>{c.quote}</mark>”</Quote>
									</div>
								))}
							</div>
						</details>
					)}
				</section>
			)}

			<h2>Places</h2>
			{locations.isPending && <Loading />}
			<div className="grid" style={{ '--min': '240px' } as React.CSSProperties}>
				{(locations.data ?? []).map((l) => {
					const n = sceneCount.get(l.id) ?? 0;
					return (
						<article key={l.id} className="card card--flat place">
							<div className="card__kicker"><Icon name="place" />{n} {n === 1 ? 'scene' : 'scenes'}</div>
							<h3>{l.name}</h3>
							{l.visualDescription && <p>{l.visualDescription}</p>}
						</article>
					);
				})}
			</div>
			{locations.data?.length === 0 && <p className="soft">No places found.</p>}
		</>
	);
}
