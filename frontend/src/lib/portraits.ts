import type { Portrait } from '../api/types';

export interface PortraitSlot {
	storyOffset: number;
	/** Every version in this slot, oldest first. */
	versions: Portrait[];
	/** What to show: the highest-version READY portrait. */
	shown: Portrait | undefined;
	/** Newest version, whatever its status. */
	latest: Portrait;
}

/** Groups portraits by slot (storyOffset) and applies the display rule: highest READY version wins. */
export function portraitSlots(portraits: Portrait[]): PortraitSlot[] {
	const bySlot = new Map<number, Portrait[]>();
	for (const p of portraits) {
		const list = bySlot.get(p.storyOffset) ?? [];
		list.push(p);
		bySlot.set(p.storyOffset, list);
	}
	return [...bySlot.entries()]
		.sort(([a], [b]) => a - b)
		.map(([storyOffset, list]) => {
			const versions = [...list].sort((a, b) => a.version - b.version);
			const ready = versions.filter((p) => p.status === 'READY');
			return { storyOffset, versions, shown: ready[ready.length - 1], latest: versions[versions.length - 1] };
		});
}

/** The slot that covers text position `offset`: the last slot starting at or before it. */
export function slotAt(slots: PortraitSlot[], offset: number): PortraitSlot | undefined {
	let found: PortraitSlot | undefined;
	for (const s of slots) if (s.storyOffset <= offset) found = s;
	return found;
}
