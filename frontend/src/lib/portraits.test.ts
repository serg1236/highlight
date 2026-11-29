import { describe, expect, it } from 'vitest';
import { currentPanelImage, type Panel, type PanelImage, type Portrait } from '../api/types';
import { portraitSlots, slotAt } from './portraits';

const portrait = (id: number, storyOffset: number, version: number, status: Portrait['status']): Portrait => ({
	id, characterId: 1, kind: storyOffset ? 'LOOK' : 'BASE', status, storyOffset, version, parentId: null, description: null,
	userPrompt: null, invented: false, model: null, costUsd: 0, errorMessage: null, imageUrl: status === 'READY' ? `/api/portraits/${id}/image` : null,
	createdAt: '', updatedAt: '',
});

describe('portraitSlots', () => {
	const slots = portraitSlots([
		portrait(3, 5000, 1, 'READY'),
		portrait(1, 0, 1, 'READY'),
		portrait(2, 0, 2, 'FAILED'),
		portrait(4, 0, 3, 'GENERATING'),
	]);

	it('groups by story offset in order', () => {
		expect(slots.map((s) => s.storyOffset)).toEqual([0, 5000]);
	});

	it('shows the highest READY version; a failed or running newer version does not replace it', () => {
		expect(slots[0].shown?.id).toBe(1);
		expect(slots[0].latest.id).toBe(4);
		expect(slots[0].versions.map((v) => v.version)).toEqual([1, 2, 3]);
	});

	it('finds the slot covering an offset', () => {
		expect(slotAt(slots, 0)?.storyOffset).toBe(0);
		expect(slotAt(slots, 4999)?.storyOffset).toBe(0);
		expect(slotAt(slots, 9000)?.storyOffset).toBe(5000);
	});
});

describe('currentPanelImage', () => {
	const image = (id: number, version: number, status: PanelImage['status']): PanelImage => ({
		id, panelId: 1, version, status, userPrompt: null, model: null, costUsd: 0, errorMessage: null, reviewScore: null,
		attempts: 1, imageUrl: null, bubbleArea: null, bubbles: null, captions: null, createdAt: '', updatedAt: '',
	});

	it('picks the highest-version READY image', () => {
		const panel = { images: [image(1, 1, 'READY'), image(2, 2, 'READY'), image(3, 3, 'FAILED')] } as Panel;
		expect(currentPanelImage(panel)?.id).toBe(2);
	});

	it('is undefined while nothing is drawn', () => {
		expect(currentPanelImage({ images: [image(1, 1, 'GENERATING')] } as Panel)).toBeUndefined();
	});
});
