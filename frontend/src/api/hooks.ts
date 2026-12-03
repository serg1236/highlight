import { useMutation, useQuery, useQueryClient, type QueryClient } from '@tanstack/react-query';
import { useCallback, useRef } from 'react';
import { api } from './client';
import type {
	Book, Character, CharacterState, CharacterVoice, Comic, ComicCreated, ComicRequest, Location, Narration, PanelImage, Portrait,
	SavedBubble, SavedCaption, Scene, Setting,
} from './types';

const POLL_MS = 3000;

/** Voicing a strip takes seconds, so its progress is polled more often. */
const NARRATION_POLL_MS = 1500;

export const FINAL = new Set(['READY', 'FAILED']);
/** Characters, scenes, comics and portraits exist from GENERATING_CHARACTERS on. */
export const isBookUsable = (b?: Book) => b?.status === 'GENERATING_CHARACTERS' || b?.status === 'READY';
/** Only a finished book can be archived. */
export const canArchive = (b: Book) => FINAL.has(b.status);

export const isComicWorking = (c?: Comic) =>
	!!c && (!FINAL.has(c.status)
		|| (c.panels ?? []).some((p) => p.images.some((i) => i.status === 'PENDING' || i.status === 'GENERATING')));

const portraitWorking = (list?: Portrait[]) => !!list?.some((p) => p.status === 'PENDING' || p.status === 'GENERATING');

/* ---------- Books ---------- */

export const useBooks = () =>
	useQuery({
		queryKey: ['books'],
		queryFn: () => api.get<Book[]>('/api/books'),
		refetchInterval: (q) => (q.state.data?.some((b) => !FINAL.has(b.status)) ? POLL_MS : false),
	});

export const useBook = (bookId: number) =>
	useQuery({
		queryKey: ['book', bookId],
		queryFn: () => api.get<Book>(`/api/books/${bookId}`),
		refetchInterval: (q) => (q.state.data && !FINAL.has(q.state.data.status) ? POLL_MS : false),
	});

export const useUploadBook = () => {
	const qc = useQueryClient();
	return useMutation({
		mutationFn: (file: File) => {
			const form = new FormData();
			form.append('file', file);
			return api.upload<Book>('/api/books', form);
		},
		onSuccess: () => qc.invalidateQueries({ queryKey: ['books'] }),
	});
};

export const useDeleteBook = () => {
	const qc = useQueryClient();
	return useMutation({
		mutationFn: (bookId: number) => api.del(`/api/books/${bookId}`),
		onSuccess: () => qc.invalidateQueries({ queryKey: ['books'] }),
	});
};

/** Puts a finished book into the archive, where it is read-only, or returns it to the shelf. */
export const useArchiveBook = () => {
	const qc = useQueryClient();
	return useMutation({
		mutationFn: ({ bookId, archived }: { bookId: number; archived: boolean }) =>
			archived ? api.post<Book>(`/api/books/${bookId}/archive`) : api.del<Book>(`/api/books/${bookId}/archive`),
		onSuccess: (book) => {
			qc.setQueryData(['book', book.id], book);
			return qc.invalidateQueries({ queryKey: ['books'] });
		},
	});
};

/* ---------- Book content (only meaningful once the book is usable) ---------- */

export const useCharacters = (bookId: number, enabled = true) =>
	useQuery({
		queryKey: ['characters', bookId],
		queryFn: () => api.get<Character[]>(`/api/books/${bookId}/characters`),
		enabled,
	});

export const useScenes = (bookId: number, dialogOnly = false, enabled = true) =>
	useQuery({
		queryKey: ['scenes', bookId, dialogOnly],
		queryFn: () => api.get<Scene[]>(`/api/books/${bookId}/scenes?dialogOnly=${dialogOnly}`),
		enabled,
	});

export const useLocations = (bookId: number, enabled = true) =>
	useQuery({
		queryKey: ['locations', bookId],
		queryFn: () => api.get<Location[]>(`/api/books/${bookId}/locations`),
		enabled,
	});

export const useSetting = (bookId: number, enabled = true) =>
	useQuery({
		queryKey: ['setting', bookId],
		queryFn: () => api.get<Setting>(`/api/books/${bookId}/setting`),
		enabled,
		retry: false,
	});

/* ---------- Characters and portraits ---------- */

export const useCharacterState = (characterId: number, offset: number) =>
	useQuery({
		queryKey: ['state', characterId, offset],
		queryFn: () => api.get<CharacterState>(`/api/characters/${characterId}/state?offset=${offset}`),
		placeholderData: (prev) => prev,
	});

/** Polls while a portrait is being drawn, and always while `pollWhile` is set (e.g. the book's first portraits). */
export const usePortraits = (characterId: number, pollWhile = false) =>
	useQuery({
		queryKey: ['portraits', characterId],
		queryFn: () => api.get<Portrait[]>(`/api/characters/${characterId}/portraits`),
		refetchInterval: (q) => (pollWhile || portraitWorking(q.state.data) ? POLL_MS : false),
	});

const usePortraitInvalidation = (characterId: number, bookId: number) => {
	const qc = useQueryClient();
	return () => {
		qc.invalidateQueries({ queryKey: ['portraits', characterId] });
		qc.invalidateQueries({ queryKey: ['characters', bookId] });
		qc.invalidateQueries({ queryKey: ['book', bookId] });
	};
};

export const useRequestPortrait = (characterId: number, bookId: number) => {
	const invalidate = usePortraitInvalidation(characterId, bookId);
	return useMutation({
		mutationFn: (offset?: number) =>
			api.post<Portrait>(`/api/characters/${characterId}/portraits${offset !== undefined ? `?offset=${offset}` : ''}`),
		onSuccess: invalidate,
	});
};

export const useEditPortrait = (characterId: number, bookId: number) => {
	const invalidate = usePortraitInvalidation(characterId, bookId);
	return useMutation({
		mutationFn: ({ portraitId, prompt }: { portraitId: number; prompt: string }) =>
			api.post<Portrait>(`/api/portraits/${portraitId}/edits`, { prompt }),
		onSuccess: invalidate,
	});
};

/* ---------- Character voices ---------- */

/** Has the AI choose a voice from the voice library (a different one when there is a voice); takes up to a minute. */
export const useChooseVoice = (characterId: number, bookId: number) => {
	const qc = useQueryClient();
	return useMutation({
		mutationFn: (prompt?: string) => api.post<CharacterVoice>(`/api/characters/${characterId}/voice`, { prompt }),
		onSuccess: () => qc.invalidateQueries({ queryKey: ['characters', bookId] }),
	});
};

export const useDeleteVoice = (characterId: number, bookId: number) => {
	const qc = useQueryClient();
	return useMutation({
		mutationFn: () => api.del(`/api/characters/${characterId}/voice`),
		onSuccess: () => qc.invalidateQueries({ queryKey: ['characters', bookId] }),
	});
};

/* ---------- Comics ---------- */

export const useComics = (bookId: number, enabled = true) =>
	useQuery({
		queryKey: ['comics', bookId],
		queryFn: () => api.get<Comic[]>(`/api/books/${bookId}/comics`),
		enabled,
		refetchInterval: (q) => (q.state.data?.some((c) => !FINAL.has(c.status)) ? POLL_MS : false),
	});

export const useComic = (comicId: number) =>
	useQuery({
		queryKey: ['comic', comicId],
		queryFn: () => api.get<Comic>(`/api/comics/${comicId}`),
		refetchInterval: (q) => (isComicWorking(q.state.data) ? POLL_MS : false),
	});

export const useCreateComic = (bookId: number) => {
	const qc = useQueryClient();
	return useMutation({
		mutationFn: (req: ComicRequest) => api.post<ComicCreated>(`/api/books/${bookId}/comics`, req),
		onSuccess: () => qc.invalidateQueries({ queryKey: ['comics', bookId] }),
	});
};

export const useDeleteComic = (bookId: number) => {
	const qc = useQueryClient();
	return useMutation({
		mutationFn: (comicId: number) => api.del(`/api/comics/${comicId}`),
		onSuccess: () => qc.invalidateQueries({ queryKey: ['comics', bookId] }),
	});
};

export const useRedrawPanel = (comicId: number) => {
	const qc = useQueryClient();
	return useMutation({
		mutationFn: ({ panelId, prompt }: { panelId: number; prompt?: string }) =>
			api.post<PanelImage>(`/api/panels/${panelId}/images`, prompt ? { prompt } : {}),
		onSuccess: () => qc.invalidateQueries({ queryKey: ['comic', comicId] }),
	});
};

/* ---------- Narration (the comic read aloud) ---------- */

/** Voices are being chosen or clips generated. */
export const narrationWorking = (n?: Narration) => n?.status === 'CASTING' || n?.status === 'GENERATING';

/** The comic's voiced segments; only for a READY comic. Never starts generation. */
export const useNarration = (comicId: number, enabled: boolean) =>
	useQuery({
		queryKey: ['narration', comicId],
		queryFn: () => api.get<Narration>(`/api/comics/${comicId}/narration`),
		enabled,
		refetchInterval: (q) => (narrationWorking(q.state.data) ? NARRATION_POLL_MS : false),
	});

/** Generates the clips that are missing, out of date or failed. */
export const useGiveVoice = (comicId: number) => {
	const qc = useQueryClient();
	return useMutation({
		mutationFn: () => api.post<Narration>(`/api/comics/${comicId}/narration`),
		onSuccess: (narration) => qc.setQueryData(['narration', comicId], narration),
	});
};

/* ---------- Lettering (the reader's bubbles and captions, per panel image) ---------- */

export type LetteringChange =
	| { kind: 'bubbles'; bubbles: SavedBubble[] }
	| { kind: 'captions'; captions: SavedCaption[] }
	| { kind: 'reset' };

interface SaveQueue { running: boolean; pending: LetteringChange | null }

/** Puts an image's saved lettering into the cached comic, so a remount or refetch shows what the server has. */
function patchLettering(qc: QueryClient, comicId: number, imageId: number, bubbles: SavedBubble[] | null, captions: SavedCaption[] | null) {
	qc.setQueryData<Comic>(['comic', comicId], (c) => c && {
		...c,
		panels: c.panels && c.panels.map((p) => ({
			...p,
			images: p.images.map((i) => (i.id === imageId ? { ...i, bubbles, captions } : i)),
		})),
	});
}

/**
 * Saves lettering changes. Requests for one image go one at a time and only the newest waiting change is sent, so an
 * older save can never land after a newer one. A failed save is reported and the next change sends everything again.
 */
export function useLetteringSaver(comicId: number, onError: (e: unknown) => void) {
	const qc = useQueryClient();
	const queues = useRef(new Map<number, SaveQueue>());
	const reportError = useRef(onError);
	reportError.current = onError;

	const drain = useCallback(async (imageId: number, queue: SaveQueue) => {
		queue.running = true;
		while (queue.pending) {
			const change = queue.pending;
			queue.pending = null;
			try {
				if (change.kind === 'reset') {
					await api.del(`/api/panel-images/${imageId}/lettering`);
					if (!queue.pending) patchLettering(qc, comicId, imageId, null, null);
				} else {
					const saved = change.kind === 'bubbles'
						? await api.put<PanelImage>(`/api/panel-images/${imageId}/bubbles`, { bubbles: change.bubbles })
						: await api.put<PanelImage>(`/api/panel-images/${imageId}/captions`, { captions: change.captions });
					if (!queue.pending) patchLettering(qc, comicId, imageId, saved.bubbles, saved.captions);
				}
				// Edited words make their clips out of date.
				void qc.invalidateQueries({ queryKey: ['narration', comicId] });
			} catch (e) {
				reportError.current(e);
			}
		}
		queue.running = false;
	}, [qc, comicId]);

	return useCallback((imageId: number, change: LetteringChange) => {
		let queue = queues.current.get(imageId);
		if (!queue) {
			queue = { running: false, pending: null };
			queues.current.set(imageId, queue);
		}
		queue.pending = change;
		// Forget the saved lettering at once, so the page doesn't fall back to it while the reset is on its way.
		if (change.kind === 'reset') patchLettering(qc, comicId, imageId, null, null);
		if (!queue.running) void drain(imageId, queue);
	}, [qc, comicId, drain]);
}
