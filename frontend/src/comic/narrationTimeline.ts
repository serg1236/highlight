import type { NarrationSegment, Panel } from '../api/types';

/** How long a panel with nothing to say stays highlighted. */
export const HOLD_MS = 2000;

export type TimelineStep =
	/** Play one clip; lineIndex is null for the panel's narration. */
	| { kind: 'clip'; panelId: number; lineIndex: number | null; audioUrl: string }
	/** Show a panel with nothing playable for a moment. */
	| { kind: 'hold'; panelId: number; ms: number };

const playable = (s: NarrationSegment): s is NarrationSegment & { audioUrl: string } =>
	(s.status === 'READY' || s.status === 'STALE') && !!s.audioUrl;

/**
 * What playback goes through, panel by panel in reading order: each panel's narration, then its lines. A panel
 * without a playable clip (no words, or clips not generated) is held for HOLD_MS instead.
 */
export function narrationTimeline(panels: Panel[], segments: NarrationSegment[]): TimelineStep[] {
	const byPanel = new Map<number, NarrationSegment[]>();
	for (const s of segments) byPanel.set(s.panelId, [...(byPanel.get(s.panelId) ?? []), s]);
	const steps: TimelineStep[] = [];
	for (const panel of [...panels].sort((a, b) => a.panelIndex - b.panelIndex)) {
		const clips = (byPanel.get(panel.id) ?? [])
			.filter(playable)
			.sort((a, b) => (a.lineIndex ?? -1) - (b.lineIndex ?? -1));
		if (clips.length === 0) {
			steps.push({ kind: 'hold', panelId: panel.id, ms: HOLD_MS });
			continue;
		}
		for (const s of clips) steps.push({ kind: 'clip', panelId: panel.id, lineIndex: s.lineIndex, audioUrl: s.audioUrl });
	}
	return steps;
}
