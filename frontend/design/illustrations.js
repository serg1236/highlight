/*
 * highlight — icons and illustrations.
 * - Icons: 24px line icons, 2px round strokes, currentColor. Use <svg class="ico"><use href="#i-name"/></svg>.
 * - Art: HL.art.<name>(options) returns SVG markup coloured by CSS variables, so it follows the theme.
 *   Any element with data-art="name" (and data-* options) is filled in on load.
 */
(() => {
	const ICONS = {
		mark: '',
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
		coin: '<circle cx="12" cy="12" r="8.5"/><path d="M14.6 9.3c-.5-.8-1.5-1.3-2.6-1.3-1.5 0-2.6.8-2.6 2s1.1 1.6 2.6 2 2.6.8 2.6 2-1.1 2-2.6 2c-1.1 0-2.1-.5-2.6-1.3M12 6.3V8M12 16v1.7"/>',
		sparkle: '<path d="M12 3.5c.6 4.3 2.2 5.9 6.5 6.5-4.3.6-5.9 2.2-6.5 6.5-.6-4.3-2.2-5.9-6.5-6.5 4.3-.6 5.9-2.2 6.5-6.5z"/><path d="M18.5 15.5c.2 1.6.9 2.3 2.5 2.5-1.6.2-2.3.9-2.5 2.5-.2-1.6-.9-2.3-2.5-2.5 1.6-.2 2.3-.9 2.5-2.5z"/>',
		eye: '<path d="M2.8 12S6.2 5.8 12 5.8 21.2 12 21.2 12 17.8 18.2 12 18.2 2.8 12 2.8 12z"/><circle cx="12" cy="12" r="2.8"/>',
		layers: '<path d="M12 4l8.5 4.3L12 12.6 3.5 8.3z"/><path d="M3.5 12.2l8.5 4.3 8.5-4.3"/><path d="M3.5 16l8.5 4.3 8.5-4.3"/>',
		more: '<path d="M6 12h.1M12 12h.1M18 12h.1" stroke-width="3"/>',
		face: '<circle cx="12" cy="12" r="8.5"/><path d="M9 10.2v.4M15 10.2v.4M9 14.8c1.7 1.5 4.3 1.5 6 0"/>',
		hanger: '<path d="M10 6.5a2 2 0 112 2v1.6"/><path d="M12 10.1L3.7 15.7c-.8.6-.4 1.8.6 1.8h15.4c1 0 1.4-1.2.6-1.8z"/>',
		hat: '<path d="M8 15.2V5.5c0-.6.4-1 1-1h6c.6 0 1 .4 1 1v9.7"/><path d="M3.5 17.5c2.5-1.6 14.5-1.6 17 0"/><path d="M8 12.2h8"/>',
		anchor: '<circle cx="12" cy="5.5" r="2"/><path d="M12 7.5V20M8 11h8M4.5 13.5c.4 4 3.6 6.5 7.5 6.5s7.1-2.5 7.5-6.5"/>',
		filter: '<path d="M4 6h16M7 12h10M10 18h4"/>',
		download: '<path d="M12 4v11M7.5 10.5L12 15l4.5-4.5"/><path d="M4.5 19.5h15"/>',
		refresh: '<path d="M19.5 7.5A8 8 0 005 9.2M4.5 16.5A8 8 0 0019 14.8"/><path d="M19.8 3.8v3.9h-3.9M4.2 20.2v-3.9h3.9"/>',
	};

	const sprite = '<svg xmlns="http://www.w3.org/2000/svg" style="display:none">' +
		Object.entries(ICONS).filter(([, d]) => d).map(([n, d]) => `<symbol id="i-${n}" viewBox="0 0 24 24">${d}</symbol>`).join('') +
		'</svg>';

	let seq = 0;
	const uid = (p) => `${p}${++seq}`;

	/* The lighthouse. state: lit (default) | off | failed. beam: sweeping wedge of light. */
	function lighthouse({ state = 'lit', beam = 'true', label = 'Lighthouse' } = {}) {
		const lit = state === 'lit';
		const id = uid('lh');
		const beamSvg = lit && beam !== 'false' ? `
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

	/* Small lighthouse whose bands fill as the book's extraction climbs. step 0–4, or failed. */
	function climb({ step = '0', failed = 'false' } = {}) {
		const s = Number(step);
		const lit = s >= 4 && failed !== 'true';
		const band = (n, d) => `<path class="o ${s > n ? 'f-rust' : 'f-paper'}" d="${d}"/>`;
		return `<svg class="art" viewBox="0 0 64 110" role="img" aria-label="Progress lighthouse, step ${s + 1} of 5">
			${lit ? '<g class="rays"><path d="M14 22l-8-3M14 30H4M50 22l8-3M50 30h10" style="stroke-width:3"/></g>' : ''}
			<path class="o f-rust" d="M21 20l11-12 11 12z" style="stroke-width:2"/>
			<rect class="o ${lit ? 'f-lamp' : 'f-glass-off'}" x="24" y="20" width="16" height="16" style="stroke-width:2"/>
			<rect class="f-ink" x="19" y="36" width="26" height="5" rx="1.5"/>
			${band(3, 'M23 41h18l1.2 13H21.8z')}
			${band(2, 'M21.8 54h20.4l1.2 13H20.6z')}
			${band(1, 'M20.6 67h22.8l1.2 13H19.4z')}
			${band(0, 'M19.4 80h25.2l1.2 13H18.2z')}
			<path class="o f-rock" d="M8 104c-1-6 4-10 10-9 3-4 10-5 14-2 5-3 14-2 16 3 6-1 10 3 8 8z" style="stroke-width:2"/>
			${failed === 'true' ? '<path class="o" style="stroke:var(--bad)" d="M46 4l-5 9h6l-5 9"/>' : ''}
		</svg>`;
	}

	function mark({ size = '36' } = {}) {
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

	function appIcon() {
		return `<svg viewBox="0 0 120 120" role="img" aria-label="App icon">
			<defs><clipPath id="ai-c"><rect width="120" height="120" rx="28"/></clipPath>
			<linearGradient id="ai-b" x1="0" x2="1"><stop offset="0" stop-color="#F4C04E" stop-opacity=".9"/><stop offset="1" stop-color="#F4C04E" stop-opacity="0"/></linearGradient></defs>
			<g clip-path="url(#ai-c)">
				<rect width="120" height="120" fill="#2F5E66"/>
				<path d="M60 42L130 22v40z" fill="url(#ai-b)"/>
				<path d="M0 96q15-6 30 0t30 0 30 0 30 0v24H0z" fill="#3F7A7C"/>
				<path d="M48 30l12-12 12 12z" fill="#C2502F" stroke="#33291F" stroke-width="2.5" stroke-linejoin="round"/>
				<rect x="51" y="30" width="18" height="14" fill="#F4C04E" stroke="#33291F" stroke-width="2.5"/>
				<rect x="46" y="44" width="28" height="5" rx="1.5" fill="#33291F"/>
				<path d="M48 104l4-55h16l4 55z" fill="#FFF8EA"/>
				<path d="M52 49h16l1 14H51zM50.4 72h19.2l1 14H49.4z" fill="#C2502F"/>
				<path d="M48 104l4-55h16l4 55z" fill="none" stroke="#33291F" stroke-width="2.5" stroke-linejoin="round"/>
				<path d="M30 110c0-6 6-9 12-7 4-5 14-6 18-1 6-4 18-2 20 4 6 0 10 4 10 8H30z" fill="#9A958F" stroke="#33291F" stroke-width="2.5" stroke-linejoin="round"/>
			</g>
		</svg>`;
	}

	function bottle() {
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

	function gulls() {
		return '<svg class="art" viewBox="0 0 80 30" aria-hidden="true"><path class="o f-none" d="M4 14q6-8 12 0 6-8 12 0M44 8q5-6 10 0 5-6 10 0M58 24q4-5 8 0 4-5 8 0"/></svg>';
	}

	function waves() {
		return `<svg class="art waves" viewBox="0 0 400 40" preserveAspectRatio="none" aria-hidden="true">
			<path class="o f-sea-soft" d="M-20 14q15-10 30 0t30 0 30 0 30 0 30 0 30 0 30 0 30 0 30 0 30 0 30 0 30 0 30 0 30 0 30 0v40H-20z"/>
			<path class="f-sea" style="opacity:.35" d="M-20 28q15-8 30 0t30 0 30 0 30 0 30 0 30 0 30 0 30 0 30 0 30 0 30 0 30 0 30 0 30 0 30 0v20H-20z"/>
		</svg>`;
	}

	/* Placeholder portrait in the app's art style: big round wide-set eyes with dot pupils, muted palette. */
	const PEOPLE = {
		elizabeth: { skin: '#F1C9A5', hair: '#5A3A28', style: 'bun', coat: '#9DB78F', bg: '#E6EFE6', trim: '#FFF8EA' },
		darcy: { skin: '#EFC6A2', hair: '#2E2420', style: 'short', coat: '#3E4E66', bg: '#DCE6EC', trim: '#FFF8EA', cravat: true },
		jane: { skin: '#F4D2B5', hair: '#D9B56A', style: 'bun', coat: '#D3A7BA', bg: '#F4E6EC', trim: '#FFF8EA' },
		bingley: { skin: '#F2CBA8', hair: '#B07A4A', style: 'short', coat: '#A8774E', bg: '#F3E7D6', trim: '#FFF8EA', cravat: true },
		collins: { skin: '#EBC09C', hair: '#2B2522', style: 'flat', coat: '#2F2B2E', bg: '#E8E4E0', trim: '#FFF8EA', cravat: true },
		mrsbennet: { skin: '#F0C8A6', hair: '#7A5A44', style: 'cap', coat: '#EBC062', bg: '#F8EED6', trim: '#FFF8EA' },
		lydia: { skin: '#F5D0B0', hair: '#8A5A3A', style: 'curls', coat: '#E07A5A', bg: '#F8E4DC', trim: '#FFF8EA' },
	};
	const HAIR = {
		bun: (c) => `<circle cx="60" cy="40" r="11" fill="${c}" class="o-fixed"/><path fill="${c}" class="o-fixed" d="M37 74c-3-22 8-34 23-34s26 12 23 34c-4-10-12-16-23-17-11 1-19 7-23 17z"/>`,
		short: (c) => `<path fill="${c}" class="o-fixed" d="M37 72c-4-22 8-35 24-35 15 0 26 12 22 33-2-8-6-12-10-14-8 4-20 4-30-2-3 4-5 10-6 18z"/>`,
		flat: (c) => `<path fill="${c}" class="o-fixed" d="M37 70c-2-20 8-31 23-31s25 11 23 31c-3-9-6-13-9-14H46c-3 1-6 5-9 14z"/>`,
		cap: (c) => `<path fill="${c}" class="o-fixed" d="M38 76c-3-18 6-30 22-30s25 12 22 30c-4-8-12-13-22-13s-18 5-22 13z"/><path fill="#FFF8EA" class="o-fixed" d="M33 58c2-14 14-22 27-22s25 8 27 22c-8-5-17-7-27-7s-19 2-27 7z"/>`,
		curls: (c) => `<path fill="${c}" class="o-fixed" d="M35 80c-6-10-2-20 2-24-2-12 9-19 23-19s25 7 23 19c4 4 8 14 2 24-1-10-5-17-10-20-6 3-22 3-30 0-5 3-9 10-10 20z"/><circle cx="36" cy="82" r="5" fill="${c}" class="o-fixed"/><circle cx="84" cy="82" r="5" fill="${c}" class="o-fixed"/>`,
	};
	function figure(p, { mood = 'calm' } = {}) {
		const mouth = mood === 'smirk' ? 'M54 90q6 3 11-2' : mood === 'stern' ? 'M54 91h12' : 'M55 89q5 4 10 0';
		const brows = mood === 'stern' ? '<path class="o-fixed" style="stroke-width:2" d="M45 70l9 2M75 70l-9 2"/>' : '';
		return `
			<path fill="${p.coat}" class="o-fixed" d="M16 162c2-30 20-44 44-44s42 14 44 44z"/>
			${p.cravat ? `<path fill="${p.trim}" class="o-fixed" d="M51 118l9 16 9-16z"/>` : `<path fill="${p.trim}" class="o-fixed" d="M44 121c5 7 27 7 32 0"/>`}
			<rect x="53" y="98" width="14" height="20" fill="${p.skin}" class="o-fixed"/>
			<ellipse cx="60" cy="78" rx="23" ry="25" fill="${p.skin}" class="o-fixed"/>
			${HAIR[p.style](p.hair)}
			<circle cx="50" cy="80" r="6" fill="#FFFDF8" class="o-fixed" style="stroke-width:1.8"/><circle cx="70" cy="80" r="6" fill="#FFFDF8" class="o-fixed" style="stroke-width:1.8"/>
			<circle cx="50.5" cy="80.5" r="1.8" fill="#33291F"/><circle cx="69.5" cy="80.5" r="1.8" fill="#33291F"/>
			${brows}
			<circle cx="43" cy="90" r="4" fill="#E79C8E" opacity=".45"/><circle cx="77" cy="90" r="4" fill="#E79C8E" opacity=".45"/>
			<path class="o-fixed" fill="none" style="stroke-width:2" d="${mouth}"/>`;
	}
	function portrait({ who = 'elizabeth', mood = 'calm', label } = {}) {
		const p = PEOPLE[who] || PEOPLE.elizabeth;
		return `<svg viewBox="0 0 120 160" role="img" aria-label="${label || 'Portrait of ' + who}">
			<rect width="120" height="160" fill="${p.bg}"/>
			<path d="M0 132h120v28H0z" fill="#33291F" opacity=".06"/>
			${figure(p, { mood })}
		</svg>`;
	}

	/* Placeholder comic panels: a Regency assembly room. */
	function room(w, h) {
		return `<rect width="${w}" height="${h}" fill="#F3E3C8"/>
			<rect y="${h * .72}" width="${w}" height="${h * .28}" fill="#C9A27A"/>
			<path d="M0 ${h * .72}h${w}" class="o-fixed"/>
			<path d="M0 ${h * .62}h${w}" stroke="#33291F" stroke-opacity=".25" stroke-width="2"/>`;
	}
	function windowShape(x, y, w, h) {
		return `<rect x="${x}" y="${y}" width="${w}" height="${h}" rx="${w / 2}" ry="${w / 3}" fill="#D6E7E2" class="o-fixed"/>
			<path d="M${x + w / 2} ${y + 4}V${y + h}M${x} ${y + h * .55}h${w}" class="o-fixed" style="stroke-width:2"/>
			<path d="M${x - 8} ${y - 6}c6 30 4 ${h - 10} 0 ${h + 10}h10c-4-${h * .6} 0-${h * .9} 6-${h + 10}z" fill="#C2502F" class="o-fixed" style="stroke-width:2"/>`;
	}
	function candle(x, y) {
		return `<path d="M${x} ${y}v14" class="o-fixed"/><rect x="${x - 3}" y="${y - 10}" width="6" height="10" fill="#FFF8EA" class="o-fixed" style="stroke-width:1.5"/>
			<path d="M${x} ${y - 18}c3 3 3 6 0 8-3-2-3-5 0-8z" fill="#F4C04E"/><circle cx="${x}" cy="${y - 14}" r="9" fill="#F4C04E" opacity=".2"/>`;
	}
	const fig = (who, x, y, s, mood) => `<g transform="translate(${x} ${y}) scale(${s})">${figure(PEOPLE[who], { mood })}</g>`;
	const PANELS = {
		establishing: () => `<svg viewBox="0 0 320 180" role="img" aria-label="Wide shot of a candlelit assembly room; two gentlemen talk on the right, a young woman sits on the left.">
			${room(320, 180)}${windowShape(130, 26, 40, 70)}${windowShape(230, 26, 40, 70)}${candle(40, 50)}${candle(290, 50)}
			<rect x="20" y="118" width="52" height="10" rx="3" fill="#A8774E" class="o-fixed"/>
			${fig('elizabeth', 24, 74, .42)}${fig('bingley', 176, 70, .48)}${fig('darcy', 226, 64, .52, 'stern')}
		</svg>`,
		medium: () => `<svg viewBox="0 0 320 240" role="img" aria-label="Medium shot: Bingley turns to Darcy, who stands stiffly with folded arms.">
			${room(320, 240)}${windowShape(140, 30, 44, 90)}${candle(30, 70)}
			${fig('bingley', 20, 66, 1.08)}${fig('darcy', 168, 58, 1.16, 'stern')}
		</svg>`,
		close: () => `<svg viewBox="0 0 240 320" role="img" aria-label="Close-up of Darcy looking over the room, unimpressed.">
			<rect width="240" height="320" fill="#DCE6EC"/>${candle(206, 70)}
			${fig('darcy', -10, 70, 2.1, 'stern')}
		</svg>`,
		reaction: () => `<svg viewBox="0 0 320 240" role="img" aria-label="Elizabeth, seated, has overheard and smiles to herself.">
			${room(320, 240)}${windowShape(220, 30, 44, 90)}
			${fig('elizabeth', 70, 60, 1.2, 'smirk')}
		</svg>`,
	};
	function panel({ kind = 'establishing' } = {}) {
		return (PANELS[kind] || PANELS.establishing)();
	}

	const art = { lighthouse, climb, mark, appIcon, bottle, gulls, waves, portrait, panel };
	window.HL = { art, icons: Object.keys(ICONS).filter((n) => ICONS[n]), people: Object.keys(PEOPLE) };

	const render = (root = document) => {
		for (const el of root.querySelectorAll('[data-art]')) {
			const fn = art[el.dataset.art];
			if (fn) el.innerHTML = fn({ ...el.dataset });
		}
	};
	window.HL.render = render;
	document.body.insertAdjacentHTML('afterbegin', sprite);
	render();
})();
