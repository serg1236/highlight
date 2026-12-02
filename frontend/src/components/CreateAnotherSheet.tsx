import { useState } from 'react';
import { Icon } from '../art/Art';
import { useCreateComic } from '../api/hooks';
import type { ComicRequest } from '../api/types';
import { errorMessage } from '../lib/status';
import { ErrorLine, PanelCountField, Sheet } from './ui';

/**
 * Starts one more comic of a scene that already has one, with an optional prompt that guides the script. Render it
 * only while it is open, so its fields start from the given values each time.
 */
export function CreateAnotherSheet({ bookId, sceneId, initialPrompt, initialPanelCount, onCreated, onClose }: {
	bookId: number; sceneId: number; initialPrompt?: string | null; initialPanelCount?: number | null;
	onCreated: (comicId: number) => void; onClose: () => void;
}) {
	const [prompt, setPrompt] = useState(initialPrompt ?? '');
	const [panels, setPanels] = useState<number | null>(initialPanelCount ?? null);
	const create = useCreateComic(bookId);
	const submit = () => {
		if (create.isPending) return;
		const request: ComicRequest = { sceneId };
		if (prompt.trim()) request.prompt = prompt.trim();
		if (panels != null) request.panelCount = panels;
		create.mutate(request, { onSuccess: (res) => onCreated(res.comic.id) });
	};
	return (
		<Sheet
			open
			title="Create another comic"
			onClose={onClose}
			foot={
				<>
					<button className="btn" onClick={onClose}>Cancel</button>
					<button className="btn btn--lamp" onClick={submit} disabled={create.isPending}>
						<Icon name="sparkle" />{create.isPending ? 'Starting…' : 'Create'}
					</button>
				</>
			}
		>
			<div className="stack">
				<p className="soft" style={{ margin: 0 }}>A new script and new drawings of the same scene. The comics you have stay as they are.</p>
				<div className="field">
					<label className="label" htmlFor="another-prompt">What should it show? (optional)</label>
					<textarea className="input" id="another-prompt" maxLength={500} placeholder="A part of the scene, like ‘only the argument’" value={prompt}
						onChange={(e) => setPrompt(e.target.value)}
						onKeyDown={(e) => { if (e.key === 'Enter' && (e.metaKey || e.ctrlKey)) submit(); }} />
				</div>
				<PanelCountField value={panels} onChange={setPanels} />
				{create.isError && <ErrorLine>{errorMessage(create.error, 'comic')}</ErrorLine>}
			</div>
		</Sheet>
	);
}
