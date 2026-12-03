/*
 * Icons and illustrations ported from design/illustrations.js.
 * Art functions return static SVG markup coloured by CSS variables (classes in components.css), so it follows the theme.
 */

export const ICONS: Record<string, string> = {
	lighthouse: '<path d="M9 21l1.3-11.5h3.4L15 21z"/><path d="M10 9.5V6.8h4v2.7"/><path d="M9.4 6.8L12 3.6l2.6 3.2z"/><path d="M9.9 15h4.2"/><path d="M4.5 6.5l2.2.6M4.5 9.6l2.2-.5M19.5 6.5l-2.2.6M19.5 9.6l-2.2-.5"/><path d="M6 21h12"/>',
	shelf: '<path d="M3.5 20.5h17"/><path d="M5.5 20.5V6h3.2v14.5"/><path d="M8.7 20.5V4h3.4v16.5"/><path d="M13.6 20.5l2.4-14 3.2.6-2.3 13.4"/>',
	bottle: '<path d="M10 2.8h4"/><path d="M10.6 2.8v3.6c0 .9-3.1 2-3.1 5.2v8.2c0 .8.6 1.4 1.4 1.4h6.2c.8 0 1.4-.6 1.4-1.4v-8.2c0-3.2-3.1-4.3-3.1-5.2V2.8"/><path d="M9.8 12.5h4.4v5H9.8z"/>',
	upload: '<path d="M12 15V4M7.5 8.5L12 4l4.5 4.5"/><path d="M4.5 15v3.5c0 1 .8 1.8 1.8 1.8h11.4c1 0 1.8-.8 1.8-1.8V15"/>',
	spyglass: '<path d="M3 14.5l11.5-6 2 3.8-11.5 6z"/><path d="M14.5 8.5l3.2-1.7 2.1 3.9-3.3 1.6"/><path d="M8.5 16.6L6.4 21M9.6 16.1l2.2 4.9"/>',
	cast: '<circle cx="12" cy="8" r="4"/><path d="M4.5 20.5c.8-4 3.9-6 7.5-6s6.7 2 7.5 6"/>',
	scenes: '<path d="M12 6.2C10 4.7 7 4.2 3.8 4.6v14.2c3.2-.4 6.2.1 8.2 1.6 2-1.5 5-2 8.2-1.6V4.6C17 4.2 14 4.7 12 6.2z"/><path d="M12 6.2v14.2"/>',
	world: '<circle cx="12" cy="12" r="8.5"/><path d="M15.6 8.4l-2 5.2-5.2 2 2-5.2z"/>',
	place: '<path d="M6.5 21V3.8"/><path d="M6.5 4.2h11l-2.6 3.6 2.6 3.6h-11"/>',
	comics: '<rect x="3.5" y="3.5" width="7.5" height="7.5" rx="1.2"/><rect x="13" y="3.5" width="7.5" height="4.5" rx="1.2"/><rect x="13" y="10" width="7.5" height="10.5" rx="1.2"/><rect x="3.5" y="13" width="7.5" height="7.5" rx="1.2"/>',
	pencil: '<path d="M4 20l1.1-4.3L15.6 5.2a2.1 2.1 0 013 3L8.1 18.8z"/><path d="M13.9 6.9l3 3"/>',
	brush: '<path d="M19.6 3.6a1.9 1.9 0 012.1 2.1L13.4 13l-2.3-2.3z"/><path d="M10.6 12.2c-2.3 0-3.8 1.6-3.8 3.6 0 1.5-1 2.6-3.3 2.6 1.1 1.6 3.4 2.3 5.6 1.7 2.3-.6 3.8-2.4 3.7-4.6"/>',
	trash: '<path d="M4.5 7h15M9.8 4h4.4"/><path d="M6.8 7l1 13h8.4l1-13"/><path d="M10.3 11v5.5M13.7 11v5.5"/>',
	back: '<path d="M19 12H5.5M11 6l-6 6 6 6"/>',
	next: '<path d="M5 12h13.5M13 6l6 6-6 6"/>',
	close: '<path d="M6 6l12 12M18 6L6 18"/>',
	plus: '<path d="M12 5v14M5 12h14"/>',
	check: '<path d="M5 12.6l4.4 4.4L19 7.4"/>',
	alert: '<path d="M12 4l9 15.5H3z"/><path d="M12 10v4"/><path d="M12 17.2v.1"/>',
	info: '<circle cx="12" cy="12" r="8.5"/><path d="M12 11v5.5"/><path d="M12 7.8v.1"/>',
	clock: '<circle cx="12" cy="12" r="8.5"/><path d="M12 7.5V12l3 2"/>',
	sun: '<circle cx="12" cy="12" r="4"/><path d="M12 3v2M12 19v2M3 12h2M19 12h2M5.6 5.6l1.4 1.4M17 17l1.4 1.4M5.6 18.4L7 17M17 7l1.4-1.4"/>',
	moon: '<path d="M19.5 14.5A8 8 0 019.5 4.5a8 8 0 1010 10z"/>',
	dawn: '<path d="M3 18h18M7 18a5 5 0 0110 0"/><path d="M12 6.5V9M5.5 10.5l1.6 1.4M18.5 10.5l-1.6 1.4"/>',
	bubble: '<path d="M4 7c0-1.7 1.3-3 3-3h10c1.7 0 3 1.3 3 3v6.5c0 1.7-1.3 3-3 3h-6.2L6.5 20v-3.5C5 16.4 4 15.2 4 13.5z"/>',
	quote: '<path d="M9.8 7.5C7 8.4 5 10.6 5 13.8V17h4.6v-4.4H7.2c.2-1.6 1.3-2.8 3.1-3.4zM18.8 7.5c-2.8.9-4.8 3.1-4.8 6.3V17h4.6v-4.4h-2.4c.2-1.6 1.3-2.8 3.1-3.4z"/>',
	sparkle: '<path d="M12 3.5c.6 4.3 2.2 5.9 6.5 6.5-4.3.6-5.9 2.2-6.5 6.5-.6-4.3-2.2-5.9-6.5-6.5 4.3-.6 5.9-2.2 6.5-6.5z"/><path d="M18.5 15.5c.2 1.6.9 2.3 2.5 2.5-1.6.2-2.3.9-2.5 2.5-.2-1.6-.9-2.3-2.5-2.5 1.6-.2 2.3-.9 2.5-2.5z"/>',
	eye: '<path d="M2.8 12S6.2 5.8 12 5.8 21.2 12 21.2 12 17.8 18.2 12 18.2 2.8 12 2.8 12z"/><circle cx="12" cy="12" r="2.8"/>',
	layers: '<path d="M12 4l8.5 4.3L12 12.6 3.5 8.3z"/><path d="M3.5 12.2l8.5 4.3 8.5-4.3"/><path d="M3.5 16l8.5 4.3 8.5-4.3"/>',
	more: '<path d="M6 12h.1M12 12h.1M18 12h.1" stroke-width="3"/>',
	face: '<circle cx="12" cy="12" r="8.5"/><path d="M9 10.2v.4M15 10.2v.4M9 14.8c1.7 1.5 4.3 1.5 6 0"/>',
	hanger: '<path d="M10 6.5a2 2 0 112 2v1.6"/><path d="M12 10.1L3.7 15.7c-.8.6-.4 1.8.6 1.8h15.4c1 0 1.4-1.2.6-1.8z"/>',
	hat: '<path d="M8 15.2V5.5c0-.6.4-1 1-1h6c.6 0 1 .4 1 1v9.7"/><path d="M3.5 17.5c2.5-1.6 14.5-1.6 17 0"/><path d="M8 12.2h8"/>',
	buoy: '<circle cx="12" cy="4.2" r="1.7"/><path d="M11 6l-2 6M13 6l2 6M10.2 9h3.6"/><path d="M6 18v-4.6c0-.8.6-1.4 1.4-1.4h9.2c.8 0 1.4.6 1.4 1.4V18"/><path d="M6 15.4h12"/><path d="M2.5 20q2.4-2 4.75 0t4.75 0 4.75 0 4.75 0"/>',
	anchor: '<circle cx="12" cy="5.5" r="2"/><path d="M12 7.5V20M8 11h8M4.5 13.5c.4 4 3.6 6.5 7.5 6.5s7.1-2.5 7.5-6.5"/>',
	filter: '<path d="M4 6h16M7 12h10M10 18h4"/>',
	download: '<path d="M12 4v11M7.5 10.5L12 15l4.5-4.5"/><path d="M4.5 19.5h15"/>',
	refresh: '<path d="M19.5 7.5A8 8 0 005 9.2M4.5 16.5A8 8 0 0019 14.8"/><path d="M19.8 3.8v3.9h-3.9M4.2 20.2v-3.9h3.9"/>',
	play: '<path d="M8 5.5v13l10.5-6.5z"/>',
	pause: '<path d="M9 5.5v13M15 5.5v13"/>',
	stop: '<rect x="6.5" y="6.5" width="11" height="11" rx="1.5"/>',
	voice: '<path d="M4 9.5h3.5L12 6v12l-4.5-3.5H4z"/><path d="M15.5 9.2a4 4 0 010 5.6M18 6.8a7.5 7.5 0 010 10.4"/>',
};

export const iconSprite = (): string =>
	Object.entries(ICONS).map(([n, d]) => `<symbol id="i-${n}" viewBox="0 0 24 24">${d}</symbol>`).join('');

let seq = 0;
const uid = (p: string) => `${p}${++seq}`;

export type LighthouseState = 'lit' | 'off' | 'failed';

export function lighthouse({ state = 'lit', beam = true, label = 'Lighthouse' }: { state?: LighthouseState; beam?: boolean; label?: string } = {}): string {
	const lit = state === 'lit';
	const id = uid('lh');
	const beamSvg = lit && beam ? `
		<defs>
			<linearGradient id="${id}l" x1="1" x2="0"><stop offset="0" style="stop-color:var(--lamp);stop-opacity:.75"/><stop offset="1" style="stop-color:var(--lamp);stop-opacity:0"/></linearGradient>
			<linearGradient id="${id}r" x1="0" x2="1"><stop offset="0" style="stop-color:var(--lamp);stop-opacity:.75"/><stop offset="1" style="stop-color:var(--lamp);stop-opacity:0"/></linearGradient>
		</defs>
		<g class="beam"><path d="M100 76L-90 36v80z" fill="url(#${id}l)"/><path d="M100 76l190-40v80z" fill="url(#${id}r)"/></g>` : '';
	const rays = lit ? '<g class="rays"><path d="M64 60l-14-6M62 76H44M64 92l-14 6M136 60l14-6M138 76h18M136 92l14 6"/></g>' : '';
	const storm = state === 'failed' ? `
		<g><path class="o f-card" d="M128 30c0-9 9-14 16-10 4-8 18-8 21 2 9 0 12 11 5 15H134c-6 0-8-4-6-7z"/>
		<path class="o" style="stroke:var(--sea)" d="M140 44l-4 9M152 44l-4 9M164 44l-4 9"/></g>` : '';
	return `<svg class="art lighthouse" viewBox="0 0 200 300" role="img" aria-label="${label}">
		${beamSvg}${rays}${storm}
		<path class="o f-rust" d="M76 60L100 33l24 27z"/>
		<rect class="o f-rust" x="71" y="57" width="58" height="7" rx="3.5"/>
		<g class="flag"><path class="o" d="M100 33V14"/><path class="o f-lamp" d="M100 14l15 3-6 3.5 6 3.5-15 1z"/></g>
		<rect class="o ${lit ? 'f-lamp' : 'f-glass-off'}" x="82" y="64" width="36" height="38"/>
		${lit ? '<circle class="f-core" cx="100" cy="78" r="9"/>' : ''}
		<path class="o" d="M94 64v20M106 64v20"/>
		<rect class="o f-card" x="74" y="86" width="52" height="16"/>
		<path class="o" d="M82 86v16M90 86v16M100 86v16M110 86v16M118 86v16"/>
		<rect class="o f-ink" x="68" y="101" width="64" height="9" rx="2"/>
		<path class="f-tower" d="M69 268l11-158h40l11 158z"/>
		<path class="f-rust" d="M79.9 110h40.2l2.8 40H77.1zM75.6 190h48.8l2.8 40H72.8z"/>
		<path class="o f-none" d="M69 268l11-158h40l11 158z"/>
		<rect class="f-ink" x="96" y="124" width="8" height="12" rx="1.5"/>
		<rect class="f-ink" x="96" y="164" width="8" height="12" rx="1.5"/>
		<path class="o f-ink" d="M91 268v-14a9 9 0 0118 0v14z"/>
		<path class="o f-rock" d="M34 292c-4-14 8-24 22-20 4-12 22-14 32-6 10-10 32-8 38 4 14-6 32 2 30 16 8 1 10 8 6 10H38c-4 0-5-2-4-4z"/>
		<path class="o f-none" d="M70 286c4-4 10-5 15-3M118 280c5-3 11-3 15 0M46 288c3-3 7-4 11-2"/>
	</svg>`;
}

/** Small lighthouse whose bands fill as the book's extraction climbs. step 0–4, or failed. */
export function climb({ step = 0, failed = false }: { step?: number; failed?: boolean } = {}): string {
	const lit = step >= 4 && !failed;
	const band = (n: number, d: string) => `<path class="o ${step > n ? 'f-rust' : 'f-paper'}" d="${d}"/>`;
	return `<svg class="art" viewBox="0 0 64 110" role="img" aria-label="Progress lighthouse, step ${step + 1} of 5">
		${lit ? '<g class="rays"><path d="M14 22l-8-3M14 30H4M50 22l8-3M50 30h10" style="stroke-width:3"/></g>' : ''}
		<path class="o f-rust" d="M21 20l11-12 11 12z" style="stroke-width:2"/>
		<rect class="o ${lit ? 'f-lamp' : 'f-glass-off'}" x="24" y="20" width="16" height="16" style="stroke-width:2"/>
		<rect class="f-ink" x="19" y="36" width="26" height="5" rx="1.5"/>
		${band(3, 'M23 41h18l1.2 13H21.8z')}
		${band(2, 'M21.8 54h20.4l1.2 13H20.6z')}
		${band(1, 'M20.6 67h22.8l1.2 13H19.4z')}
		${band(0, 'M19.4 80h25.2l1.2 13H18.2z')}
		<path class="o f-rock" d="M8 104c-1-6 4-10 10-9 3-4 10-5 14-2 5-3 14-2 16 3 6-1 10 3 8 8z" style="stroke-width:2"/>
		${failed ? '<path class="o" style="stroke:var(--bad)" d="M46 4l-5 9h6l-5 9"/>' : ''}
	</svg>`;
}

export function mark(size = 36): string {
	return `<svg viewBox="0 0 40 40" width="${size}" height="${size}" aria-hidden="true">
		<g class="rays" style="stroke-width:2.4"><path d="M9.5 10.5L5 9M9 14.5H4M30.5 10.5L35 9M31 14.5h5"/></g>
		<path class="o f-rust" style="stroke-width:1.7" d="M13.5 9.5L20 3.5l6.5 6z"/>
		<rect class="o f-lamp" style="stroke-width:1.7" x="15.5" y="9.5" width="9" height="7"/>
		<rect class="f-ink" x="13.5" y="16.3" width="13" height="2.6" rx="1"/>
		<path class="f-tower" d="M14.2 36.5l1.8-17.6h8l1.8 17.6z"/>
		<path class="f-rust" d="M16 18.9h8l.55 5.4h-9.1zM15.1 28.3h9.8l.55 4.6H14.55z"/>
		<path class="o f-none" style="stroke-width:1.7" d="M14.2 36.5l1.8-17.6h8l1.8 17.6z"/>
		<path class="o" style="stroke-width:1.7" d="M8.5 37h23"/>
	</svg>`;
}

export function bottle(): string {
	return `<svg class="art" viewBox="0 0 180 110" role="img" aria-label="A message in a bottle">
		<g transform="rotate(-10 90 56)">
			<path class="o f-sea-soft" style="fill-opacity:.55" d="M34 40h70c9 0 15 6 15 16s-6 16-15 16H34c-9 0-15-6-15-16s6-16 15-16z"/>
			<path class="o f-sea-soft" style="fill-opacity:.55" d="M119 47h22c3 0 5 2 5 4v10c0 2-2 4-5 4h-22"/>
			<rect class="o f-wood" x="145" y="48" width="12" height="16" rx="3"/>
			<rect class="o f-tower" x="38" y="47" width="58" height="18" rx="4" style="stroke-width:2"/>
			<path class="o" style="stroke-width:1.5" d="M46 53h36M46 59h28"/>
			<path class="o" style="stroke:var(--rust);stroke-width:3.5" d="M88 46v20"/>
			<path class="o" style="stroke:var(--card);stroke-width:3" d="M34 45h30"/>
		</g>
		<g class="waves"><path class="o f-sea-soft" d="M0 92q11-8 22 0t22 0 22 0 22 0 22 0 22 0 22 0 22 0v20H0z"/></g>
	</svg>`;
}

/** The archive's buoy: a small channel marker with a lamp, floating in its own ripple. */
export function buoy(): string {
	return `<svg class="art buoy" viewBox="0 0 80 104" aria-hidden="true">
		<g class="buoy__float">
			<g class="rays"><path d="M27 6l-7-3M26 14h-9M53 6l7-3M54 14h9" style="stroke-width:3"/></g>
			<path class="o f-none" d="M35 24L26 56M45 24l9 32M32 35h16M29 46h22M32 35l19 11M48 35L29 46" style="stroke-width:2.4"/>
			<circle class="o f-lamp" cx="40" cy="14" r="8" style="stroke-width:2"/>
			<circle class="f-core" cx="40" cy="13" r="3.5"/>
			<rect class="f-ink" x="32" y="21" width="16" height="4.5" rx="1.5"/>
			<path class="f-rust" d="M16 59q0-5 6-5h36q6 0 6 5v30q0 8-24 8t-24-8z"/>
			<path class="f-tower" d="M16 68h48v10H16z"/>
			<path class="o f-none" d="M16 59q0-5 6-5h36q6 0 6 5v30q0 8-24 8t-24-8z" style="stroke-width:2"/>
		</g>
		<path class="o f-sea-soft" d="M0 88q10-8 20 0t20 0 20 0 20 0q-4 15-40 15T0 88z" style="stroke-width:2"/>
	</svg>`;
}

export function gulls(): string {
	return '<svg class="art" viewBox="0 0 80 30" aria-hidden="true"><path class="o f-none" d="M4 14q6-8 12 0 6-8 12 0M44 8q5-6 10 0 5-6 10 0M58 24q4-5 8 0 4-5 8 0"/></svg>';
}

export function waves(): string {
	return `<svg class="art waves" viewBox="0 0 400 40" preserveAspectRatio="none" aria-hidden="true">
		<path class="o f-sea-soft" d="M-20 14q15-10 30 0t30 0 30 0 30 0 30 0 30 0 30 0 30 0 30 0 30 0 30 0 30 0 30 0 30 0 30 0v40H-20z"/>
		<path class="f-sea" style="opacity:.35" d="M-20 28q15-8 30 0t30 0 30 0 30 0 30 0 30 0 30 0 30 0 30 0 30 0 30 0 30 0 30 0 30 0 30 0v20H-20z"/>
	</svg>`;
}
