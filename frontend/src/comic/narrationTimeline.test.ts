import { describe, expect, it } from 'vitest';
import type { NarrationSegment, Panel } from '../api/types';
import { HOLD_MS, narrationTimeline } from './narrationTimeline';

const panel = (id: number, panelIndex: number) => ({ id, panelIndex }) as Panel;

const segment = (panelId: number, lineIndex: number | null, status: NarrationSegment['status'] = 'READY'): NarrationSegment => ({
	clipId: panelId * 10 + (lineIndex ?? 9),
	panelId,
	panelIndex: 0,
	lineIndex,
	kind: lineIndex === null ? 'NARRATION' : 'DIALOG',
	speakerName: null,
	status,
	audioUrl: status === 'READY' || status === 'STALE' ? `/api/audio-clips/${panelId}-${lineIndex}` : null,
	durationMs: null,
});

describe('narrationTimeline', () => {
	it('plays panels in reading order, narration before the lines', () => {
		const steps = narrationTimeline([panel(2, 1), panel(1, 0)], [segment(2, 0), segment(1, 1), segment(1, 0), segment(1, null)]);

		expect(steps).toEqual([
			{ kind: 'clip', panelId: 1, lineIndex: null, audioUrl: '/api/audio-clips/1-null' },
			{ kind: 'clip', panelId: 1, lineIndex: 0, audioUrl: '/api/audio-clips/1-0' },
			{ kind: 'clip', panelId: 1, lineIndex: 1, audioUrl: '/api/audio-clips/1-1' },
			{ kind: 'clip', panelId: 2, lineIndex: 0, audioUrl: '/api/audio-clips/2-0' },
		]);
	});

	it('holds a panel with nothing to say', () => {
		const steps = narrationTimeline([panel(1, 0), panel(2, 1)], [segment(2, 0)]);

		expect(steps).toEqual([
			{ kind: 'hold', panelId: 1, ms: HOLD_MS },
			{ kind: 'clip', panelId: 2, lineIndex: 0, audioUrl: '/api/audio-clips/2-0' },
		]);
	});

	it('plays a panel that only has narration', () => {
		expect(narrationTimeline([panel(1, 0)], [segment(1, null)])).toEqual([
			{ kind: 'clip', panelId: 1, lineIndex: null, audioUrl: '/api/audio-clips/1-null' },
		]);
	});

	it('plays stale clips and skips clips without audio, holding when none is left', () => {
		const steps = narrationTimeline([panel(1, 0), panel(2, 1)], [
			segment(1, 0, 'STALE'), segment(1, 1, 'FAILED'), segment(2, 0, 'MISSING'), segment(2, 1, 'PENDING'),
		]);

		expect(steps).toEqual([
			{ kind: 'clip', panelId: 1, lineIndex: 0, audioUrl: '/api/audio-clips/1-0' },
			{ kind: 'hold', panelId: 2, ms: HOLD_MS },
		]);
	});
});
