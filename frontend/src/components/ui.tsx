import { useEffect, useId, useRef, useState, type ReactNode } from 'react';
import { Icon, Lighthouse } from '../art/Art';
import { apiUrl } from '../api/client';

export const Tag = ({ className = '', icon, children, title }: { className?: string; icon?: string; children: ReactNode; title?: string }) => (
	<span className={`tag ${className}`} title={title}>
		{icon && <Icon name={icon} />}
		{children}
	</span>
);

export const Note = ({ kind = 'info', icon, title, children, action }: { kind?: 'ok' | 'warn' | 'bad' | 'info'; icon?: string; title: ReactNode; children?: ReactNode; action?: ReactNode }) => (
	<div className={`note note--${kind}`} role={kind === 'bad' ? 'alert' : undefined}>
		<Icon name={icon ?? { ok: 'check', warn: 'clock', bad: 'alert', info: 'info' }[kind]} />
		<div style={{ flex: 1 }}>
			<b>{title}</b>
			{children && <p>{children}</p>}
		</div>
		{action}
	</div>
);

export const ErrorLine = ({ children }: { children: ReactNode }) => (
	<span className="error" role="alert">
		<Icon name="alert" />
		<span>{children}</span>
	</span>
);

export const Meter = ({ value, max, label }: { value: number; max: number; label: string }) => (
	<div className="meter" role="progressbar" aria-label={label} aria-valuenow={value} aria-valuemin={0} aria-valuemax={max}>
		<span style={{ width: `${max ? Math.min(100, (value / max) * 100) : 0}%` }} />
	</div>
);

export const BeamWait = ({ ratio, children, still, style }: { ratio?: string; children?: ReactNode; still?: boolean; style?: React.CSSProperties }) => (
	<div className={`beam-wait${still ? ' is-still' : ''}`} style={{ aspectRatio: ratio, ...style }}>
		<span style={{ position: 'relative', zIndex: 1, padding: 8 }}>{children}</span>
	</div>
);

/** Brass porthole avatar. Shows the portrait when there is one, else the character's initial. */
export const Porthole = ({ portraitId, name, speaks, size }: { portraitId?: number | null; name: string; speaks?: boolean; size?: number }) => (
	<span className="porthole" style={size ? ({ '--size': `${size}px` } as React.CSSProperties) : undefined} title={name}>
		{portraitId ? (
			<img src={apiUrl(`/api/portraits/${portraitId}/image`)} alt="" loading="lazy" />
		) : (
			<span className="porthole__initial" aria-hidden="true">{name.trim().charAt(0).toUpperCase()}</span>
		)}
		{speaks && (
			<span className="porthole__speaks" aria-label="speaks">
				<Icon name="bubble" />
			</span>
		)}
	</span>
);

export const Loading = ({ children = 'Turning the lamp on…' }: { children?: ReactNode }) => (
	<div className="loading" role="status">
		<span className="loading__dot" />
		{children}
	</div>
);

export const Empty = ({ title, children, action, state = 'off' }: { title: string; children?: ReactNode; action?: ReactNode; state?: 'off' | 'failed' | 'lit' }) => (
	<div className="empty card card--flat">
		<Lighthouse state={state} beam={false} label="" />
		<h3 style={{ margin: 0 }}>{title}</h3>
		{children && <p style={{ margin: 0 }}>{children}</p>}
		{action}
	</div>
);

/** Modal dialog in the sheet style, with its buttons in `foot`. */
export function Sheet({ open, title, children, foot, onClose }: {
	open: boolean; title: string; children: ReactNode; foot: ReactNode; onClose: () => void;
}) {
	const ref = useRef<HTMLDialogElement>(null);
	const titleId = useId();
	useEffect(() => {
		const d = ref.current;
		if (!d) return;
		if (open && !d.open) d.showModal();
		if (!open && d.open) d.close();
	}, [open]);
	return (
		<dialog ref={ref} className="sheet sheet--dialog" aria-labelledby={titleId} onClose={onClose} onCancel={onClose}>
			<div className="sheet__head">
				<h3 id={titleId} style={{ margin: 0 }}>{title}</h3>
				<button className="btn btn--ghost btn--icon" aria-label="Close" onClick={onClose}>
					<Icon name="close" />
				</button>
			</div>
			{children}
			<div className="sheet__foot">{foot}</div>
		</dialog>
	);
}

/** Confirmation of a deletion. */
export function ConfirmSheet({ open, title, children, confirmLabel, busy, onConfirm, onClose }: {
	open: boolean; title: string; children: ReactNode; confirmLabel: string; busy?: boolean; onConfirm: () => void; onClose: () => void;
}) {
	return (
		<Sheet
			open={open}
			title={title}
			onClose={onClose}
			foot={
				<>
					<button className="btn" onClick={onClose}>Keep it</button>
					<button className="btn btn--primary" onClick={onConfirm} disabled={busy}>
						<Icon name="trash" />
						{confirmLabel}
					</button>
				</>
			}
		>
			<div className="soft">{children}</div>
		</Sheet>
	);
}

/** Shows an image over the whole screen while `src` is set; a click anywhere or Esc closes it. */
export function Lightbox({ src, alt, onClose }: { src: string | null; alt: string; onClose: () => void }) {
	const ref = useRef<HTMLDialogElement>(null);
	useEffect(() => {
		const d = ref.current;
		if (!d) return;
		if (src && !d.open) d.showModal();
		if (!src && d.open) d.close();
	}, [src]);
	return (
		<dialog ref={ref} className="lightbox" aria-label={alt} onClick={onClose} onClose={onClose} onCancel={onClose}>
			{src && <img src={src} alt={alt} />}
		</dialog>
	);
}

/** A short-lived message at the bottom of the screen. */
export function useToast(): [ReactNode, (msg: string, kind?: 'ok' | 'bad' | 'info') => void] {
	const [toast, setToast] = useState<{ msg: string; kind: 'ok' | 'bad' | 'info'; key: number } | null>(null);
	useEffect(() => {
		if (!toast) return;
		const t = setTimeout(() => setToast(null), 4500);
		return () => clearTimeout(t);
	}, [toast]);
	const node = toast ? (
		<div className="toast" key={toast.key} aria-live="polite">
			<Note kind={toast.kind} title={toast.msg} action={<button className="btn btn--ghost btn--icon btn--sm" aria-label="Dismiss" onClick={() => setToast(null)}><Icon name="close" /></button>} />
		</div>
	) : null;
	return [node, (msg, kind = 'info') => setToast({ msg, kind, key: Date.now() })];
}

export const Quote = ({ children, cite }: { children: ReactNode; cite?: ReactNode }) => (
	<blockquote className="quote">
		{children}
		{cite && <cite>{cite}</cite>}
	</blockquote>
);

export const MIN_PANELS = 2;
export const MAX_PANELS = 10;

/** "Let the script choose" switch plus a 2–10 stepper; `value` is null while the script chooses. */
export function PanelCountField({ value, onChange }: { value: number | null; onChange: (value: number | null) => void }) {
	const [last, setLast] = useState(4);
	const auto = value == null;
	const shown = value ?? last;
	const set = (n: number) => { setLast(n); onChange(n); };
	return (
		<div className="field">
			<span className="label">Panels</span>
			<div className="row">
				<label className="switch"><input type="checkbox" checked={auto} onChange={(e) => onChange(e.target.checked ? null : last)} /> Let the script choose</label>
				<div className="stepper">
					<button type="button" aria-label="Fewer panels" disabled={auto || shown <= MIN_PANELS} onClick={() => set(shown - 1)}>−</button>
					<output aria-live="polite">{shown}</output>
					<button type="button" aria-label="More panels" disabled={auto || shown >= MAX_PANELS} onClick={() => set(shown + 1)}>+</button>
				</div>
			</div>
		</div>
	);
}
