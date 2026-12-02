import { useEffect, useRef, useState } from 'react';
import { Icon } from '../art/Art';
import { apiUrl } from '../api/client';

type SampleState = 'idle' | 'loading' | 'playing' | 'error';

/** The one sample playing on the page; starting another stops it. */
let playing: { audio: HTMLAudioElement; stop: () => void } | null = null;

/**
 * Plays a character's voice sample ("Hi! My name is …"). The first play of a new voice is synthesized on the server,
 * so it can take a few seconds to start. Clicks never reach a surrounding link.
 */
export function VoiceSample({ url, name, compact }: { url: string; name: string; compact?: boolean }) {
	const [state, setState] = useState<SampleState>('idle');
	const own = useRef<HTMLAudioElement | null>(null);

	useEffect(() => () => {
		if (playing && playing.audio === own.current) playing.stop();
	}, []);

	const toggle = (e: React.MouseEvent) => {
		e.preventDefault();
		e.stopPropagation();
		if (state === 'loading' || state === 'playing') {
			playing?.stop();
			return;
		}
		playing?.stop();
		const audio = new Audio(apiUrl(url));
		own.current = audio;
		const stop = () => {
			audio.pause();
			audio.removeAttribute('src');
			if (playing?.audio === audio) playing = null;
			setState('idle');
		};
		playing = { audio, stop };
		audio.onended = stop;
		audio.onerror = () => {
			if (playing?.audio === audio) playing = null;
			setState('error');
		};
		setState('loading');
		audio.play().then(() => setState('playing')).catch(() => {
			if (playing?.audio === audio) playing = null;
			setState((s) => (s === 'idle' ? s : 'error'));
		});
	};

	const label = state === 'loading' ? 'Loading…' : state === 'playing' ? 'Stop' : state === 'error' ? 'Try again' : 'Hear voice';
	const title = state === 'error' ? `We couldn't play ${name}'s voice` : `Hear ${name} introduce themselves`;
	return (
		<button
			type="button"
			className={`btn btn--sm btn--ghost voice-sample${compact ? ' voice-sample--compact' : ''}${state === 'error' ? ' voice-sample--error' : ''}`}
			onClick={toggle}
			aria-label={compact ? `${label}: ${name}` : undefined}
			aria-busy={state === 'loading'}
			title={title}
		>
			<Icon name={state === 'playing' || state === 'loading' ? 'stop' : 'play'} />
			{!compact && label}
		</button>
	);
}
