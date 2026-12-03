import type { Problem, FrameworkError } from './types';

/** Origin of the API. Empty = same origin (the Vite dev server proxies /api). */
export const API_BASE: string = (import.meta.env.VITE_API_BASE ?? '').replace(/\/$/, '');

/** Turns a relative DTO path such as `/api/portraits/7/image` into a URL the browser can load. */
export const apiUrl = (path: string): string => `${API_BASE}${path}`;

export class ApiError extends Error {
	constructor(
		readonly status: number,
		readonly detail: string | null,
	) {
		super(detail ?? `Request failed with status ${status}`);
		this.name = 'ApiError';
	}
}

async function toError(res: Response): Promise<ApiError> {
	let detail: string | null = null;
	try {
		const body = (await res.json()) as Partial<Problem & FrameworkError>;
		detail = body.detail ?? null;
	} catch {
		// Body was empty or not JSON: the status alone has to do.
	}
	return new ApiError(res.status, detail);
}

async function request<T>(method: string, path: string, init: { json?: unknown; body?: BodyInit } = {}): Promise<T> {
	const headers: Record<string, string> = { Accept: 'application/json' };
	let body = init.body;
	if (init.json !== undefined) {
		headers['Content-Type'] = 'application/json';
		body = JSON.stringify(init.json);
	}
	let res: Response;
	try {
		res = await fetch(apiUrl(path), { method, headers, body });
	} catch {
		throw new ApiError(0, null);
	}
	if (!res.ok) throw await toError(res);
	if (res.status === 204) return undefined as T;
	return (await res.json()) as T;
}

export const api = {
	get: <T>(path: string) => request<T>('GET', path),
	post: <T>(path: string, json?: unknown) => request<T>('POST', path, { json }),
	put: <T>(path: string, json: unknown) => request<T>('PUT', path, { json }),
	upload: <T>(path: string, form: FormData) => request<T>('POST', path, { body: form }),
	del: <T = void>(path: string) => request<T>('DELETE', path),
};
