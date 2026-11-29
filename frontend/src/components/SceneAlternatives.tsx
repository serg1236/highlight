import { useMemo, useState } from 'react';
import { useLocation, useNavigate } from 'react-router-dom';
import { useCreateComic, useDeleteComic, useScenes } from '../api/hooks';
import type { Comic, SceneChoice } from '../api/types';
import { percentIn } from '../lib/format';
import { errorMessage } from '../lib/status';
import { ErrorLine } from './ui';

/** Router state handed from the composer to the comic page right after a prompt picked the scene. */
export interface PickedSceneState { alternatives: SceneChoice[] }

export const pickedSceneState = (alternatives: SceneChoice[] | null): PickedSceneState | undefined =>
	alternatives && alternatives.length > 0 ? { alternatives } : undefined;

/**
 * "Not this one?" list under a freshly created comic. Using an alternative deletes this comic and starts
 * a new one for that scene with the same prompt and panel count. The list lives in router state only,
 * so it is gone after a reload.
 */
export function SceneAlternatives({ comic, charCount }: { comic: Comic; charCount: number }) {
	const alternatives = (useLocation().state as PickedSceneState | null)?.alternatives ?? [];
	const navigate = useNavigate();
	const scenes = useScenes(comic.bookId);
	const create = useCreateComic(comic.bookId);
	const del = useDeleteComic(comic.bookId);
	const [chosen, setChosen] = useState<number | null>(null);
	const offsetById = useMemo(() => new Map((scenes.data ?? []).map((s) => [s.id, s.startOffset])), [scenes.data]);

	if (alternatives.length === 0) return null;

	const use = async (alt: SceneChoice) => {
		setChosen(alt.sceneId);
		try {
			await del.mutateAsync(comic.id);
		} catch {
			// The comic may already be gone; starting the chosen scene still makes sense.
		}
		create.mutate(
			{
				sceneId: alt.sceneId,
				...(comic.userPrompt ? { prompt: comic.userPrompt } : {}),
				...(comic.requestedPanelCount ? { panelCount: comic.requestedPanelCount } : {}),
			},
			{ onSuccess: (res) => navigate(`../${res.comic.id}`, { relative: 'path', replace: true }) },
		);
	};
	const busy = create.isPending || del.isPending;

	return (
		<section className="alternatives" aria-label="Other matching scenes">
			<h3 style={{ margin: 0 }}>Not this one?</h3>
			{alternatives.map((alt) => {
				const where = percentIn(offsetById.get(alt.sceneId), charCount);
				return (
					<article className="card card--flat alt" key={alt.sceneId}>
						<div>
							<div className="card__kicker">Scene {alt.sceneIndex + 1}{where ? ` · ${where}` : ''}</div>
							<p style={{ margin: '0 0 4px' }}>{alt.summary}</p>
							{alt.reason && <span className="soft small">{alt.reason}</span>}
						</div>
						<button className="btn btn--sm" onClick={() => use(alt)} disabled={busy}>
							{busy && chosen === alt.sceneId ? 'Starting…' : 'Use this'}
						</button>
					</article>
				);
			})}
			<p className="hint" style={{ margin: 0 }}>Using another scene deletes this comic and draws that one instead.</p>
			{create.isError && <ErrorLine>{errorMessage(create.error, 'comic')}</ErrorLine>}
		</section>
	);
}
