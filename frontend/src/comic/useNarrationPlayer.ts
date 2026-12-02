import { useCallback, useEffect, useRef, useState } from 'react';
import { apiUrl } from '../api/client';
import type { TimelineStep } from './narrationTimeline';

export type PlayerStatus = 'idle' | 'playing' | 'paused';

export interface NarrationPlayer {
	status: PlayerStatus;
	/** The step being played or paused; undefined while idle. */
	step: TimelineStep | undefined;
	play: () => void;
	pause: () => void;
	resume: () => void;
	stop: () => void;
}

interface Hold { id: ReturnType<typeof setTimeout>; startedAt: number; remaining: number }

/**
 * Plays a timeline step by step with one audio element: a clip moves on when it ends (or fails to load), a hold after
 * its time. `onEnd` runs when the last step finishes, not on stop.
 */
export function useNarrationPlayer(steps: TimelineStep[], onEnd: () => void): NarrationPlayer {
	const [status, setStatus] = useState<PlayerStatus>('idle');
	const [index, setIndex] = useState(-1);
	const audio = useRef<HTMLAudioElement | null>(null);
	const hold = useRef<Hold | null>(null);
	// Bumped on every start and stop, so events of an earlier run are ignored.
	const run = useRef(0);
	// Moves past the current step; does nothing when called again for the same step.
	const advance = useRef<(() => void) | null>(null);
	const stepsRef = useRef(steps);
	stepsRef.current = steps;
	const onEndRef = useRef(onEnd);
	onEndRef.current = onEnd;

	const clearHold = () => {
		if (hold.current) clearTimeout(hold.current.id);
		hold.current = null;
	};

	const halt = useCallback(() => {
		run.current += 1;
		advance.current = null;
		clearHold();
		const el = audio.current;
		if (el) {
			el.onended = null;
			el.onerror = null;
			el.pause();
			el.removeAttribute('src');
		}
		setStatus('idle');
		setIndex(-1);
	}, []);

	const startHold = (ms: number, next: () => void) => {
		hold.current = { id: setTimeout(next, ms), startedAt: Date.now(), remaining: ms };
	};

	const playStep = useCallback((i: number, token: number) => {
		if (token !== run.current) return;
		clearHold();
		const step = stepsRef.current[i];
		if (!step) {
			halt();
			onEndRef.current();
			return;
		}
		setIndex(i);
		let done = false;
		const next = () => {
			if (done) return;
			done = true;
			playStep(i + 1, token);
		};
		advance.current = next;
		if (step.kind === 'hold') {
			startHold(step.ms, next);
			return;
		}
		const el = audio.current ?? (audio.current = new Audio());
		el.onended = next;
		el.onerror = next;
		el.src = apiUrl(step.audioUrl);
		el.play().catch(skipUnlessAborted(token));
	}, [halt]);

	/** A clip that cannot play goes on to the next step; a play cut short by pause or stop does not. */
	const skipUnlessAborted = (token: number) => (e: unknown) => {
		if (token !== run.current || (e instanceof DOMException && e.name === 'AbortError')) return;
		advance.current?.();
	};

	const play = useCallback(() => {
		halt();
		const token = run.current;
		setStatus('playing');
		playStep(0, token);
	}, [halt, playStep]);

	const pause = useCallback(() => {
		if (hold.current) {
			clearTimeout(hold.current.id);
			hold.current.remaining -= Date.now() - hold.current.startedAt;
		}
		audio.current?.pause();
		setStatus((s) => (s === 'playing' ? 'paused' : s));
	}, []);

	const resume = useCallback(() => {
		const step = stepsRef.current[index];
		const next = advance.current;
		if (!step || !next) return;
		setStatus('playing');
		if (step.kind === 'hold') {
			startHold(Math.max(0, hold.current?.remaining ?? step.ms), next);
		} else {
			audio.current?.play().catch(skipUnlessAborted(run.current));
		}
	}, [index]);

	useEffect(() => halt, [halt]);

	return { status, step: status === 'idle' ? undefined : steps[index], play, pause, resume, stop: halt };
}
