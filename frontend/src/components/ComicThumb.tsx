import { Lighthouse } from '../art/Art';
import { apiUrl } from '../api/client';
import { useComic } from '../api/hooks';
import { currentPanelImage, type Comic } from '../api/types';
import { BeamWait } from './ui';

/** First drawn panel of a comic, or the beam while it is drawn, or the storm when it failed. */
export function ComicThumb({ comic }: { comic: Comic }) {
	const detail = useComic(comic.id);
	const panels = detail.data?.panels ?? [];
	const img = panels.map(currentPanelImage).find(Boolean);
	if (img?.imageUrl) {
		return (
			<div className="panel thumb">
				<img src={apiUrl(img.imageUrl)} alt="" loading="lazy" />
			</div>
		);
	}
	if (comic.status === 'FAILED') {
		return <BeamWait ratio="16/9" still><Lighthouse state="failed" beam={false} label="Failed" className="thumb__storm" /></BeamWait>;
	}
	const drawn = panels.filter((p) => p.images.some((i) => i.status === 'READY')).length;
	return <BeamWait ratio="16/9">{panels.length ? `Drawing ${drawn + 1} of ${panels.length}` : 'Writing the script…'}</BeamWait>;
}

/** Name for a comic: the prompt it was asked with, or the scene's place. */
export const comicTitle = (comic: Comic, sceneName?: string | null): string =>
	comic.userPrompt?.trim() || sceneName || `Comic ${new Date(comic.createdAt).toLocaleDateString()}`;
