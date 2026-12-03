import { useMemo } from 'react';
import { bottle, buoy, climb, gulls, iconSprite, lighthouse, mark, waves, type LighthouseState } from './svgArt';

/* The art markup is static and built in this module, never from user or API data. */
const Svg = ({ html, className, style }: { html: string; className?: string; style?: React.CSSProperties }) => (
	<span className={className} style={style} dangerouslySetInnerHTML={{ __html: html }} />
);

export const IconSprite = () => {
	const html = useMemo(iconSprite, []);
	return <svg xmlns="http://www.w3.org/2000/svg" style={{ display: 'none' }} dangerouslySetInnerHTML={{ __html: html }} />;
};

export const Icon = ({ name, className = 'ico' }: { name: string; className?: string }) => (
	<svg className={className} aria-hidden="true">
		<use href={`#i-${name}`} />
	</svg>
);

export const Lighthouse = ({ state = 'lit', beam = true, label, className }: { state?: LighthouseState; beam?: boolean; label?: string; className?: string }) => {
	const html = useMemo(() => lighthouse({ state, beam, label }), [state, beam, label]);
	return <Svg html={html} className={className} />;
};

export const Climb = ({ step, failed = false, className = 'climb__art' }: { step: number; failed?: boolean; className?: string }) => {
	const html = useMemo(() => climb({ step, failed }), [step, failed]);
	return <Svg html={html} className={className} />;
};

export const Mark = ({ size = 36 }: { size?: number }) => <Svg html={mark(size)} style={{ display: 'contents' }} />;
export const Bottle = ({ className }: { className?: string }) => <Svg html={bottle()} className={className} />;
export const Buoy = ({ className }: { className?: string }) => <Svg html={buoy()} className={className} />;
export const Gulls = ({ className }: { className?: string }) => <Svg html={gulls()} className={className} />;
export const Waves = ({ className }: { className?: string }) => <Svg html={waves()} className={className} />;
