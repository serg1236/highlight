import type { BookStatus, ComicStatus } from '../api/types';
import { ApiError } from '../api/client';

export interface StatusCopy { label: string; tag: string; help: string }

/* Wording from the styleguide's "Statuses in words and pictures" table. */
export const BOOK_STATUS: Record<BookStatus, StatusCopy & { step: number }> = {
	UPLOADED: { label: 'Book received', tag: 'tag--info', help: 'We have the file and start reading in a moment.', step: 0 },
	EXTRACTING_CHARACTERS: { label: 'Meeting the characters', tag: 'tag--info', help: 'Reading the book for its people. This takes a minute or two.', step: 1 },
	EXTRACTING_SCENES: { label: 'Mapping scenes and places', tag: 'tag--info', help: 'Reading it again for scenes. Then we build the world.', step: 2 },
	GENERATING_CHARACTERS: { label: 'Drawing portraits', tag: 'tag--warn', help: 'The book is ready to explore. Faces appear as they are drawn.', step: 3 },
	READY: { label: 'Lamp lit', tag: 'tag--ok', help: 'Everything is ready.', step: 4 },
	FAILED: { label: 'The lamp went out', tag: 'tag--bad', help: 'Upload the book again to retry.', step: 1 },
};

export const BOOK_STEPS = [
	'Book received',
	'Meeting the characters',
	'Mapping scenes and places',
	'Drawing portraits · the book opens now',
	'Lamp lit',
];

export const COMIC_STATUS: Record<ComicStatus, StatusCopy> = {
	PENDING: { label: 'Waiting its turn', tag: 'tag--info', help: 'Another comic may be drawn first.' },
	SCRIPTING: { label: 'Writing the script', tag: 'tag--info', help: 'Choosing panels and lines from the scene.' },
	DRAWING_BACKGROUND: { label: 'Painting the place', tag: 'tag--info', help: 'Drawing the empty room first, for consistency.' },
	DRAWING_PANELS: { label: 'Drawing panels', tag: 'tag--info', help: 'Each panel is checked and redrawn if needed.' },
	READY: { label: 'Ready', tag: 'tag--ok', help: 'Drag a bubble to move it, click it to change the words, pull the yellow knob to aim its tail.' },
	FAILED: { label: "Couldn't draw this", tag: 'tag--bad', help: 'Something went wrong while drawing.' },
};

type ErrorContext = 'upload' | 'comic' | 'portrait' | 'edit' | 'panel' | 'generic';

/** User-facing message for a failed request, following the styleguide's "Errors from the API" table. */
export function errorMessage(err: unknown, ctx: ErrorContext = 'generic'): string {
	if (!(err instanceof ApiError)) return 'Something went wrong. Try again.';
	const { status, detail } = err;
	if (status === 0) return "We can't reach the server. Check that it is running.";
	if (ctx === 'upload' && status === 413) return 'This book is over 50 MB. Try a version without images.';
	if (ctx === 'upload' && status === 400) return detail ?? "We can't read this file. Use EPUB, FB2 or UTF-8 TXT.";
	if (ctx === 'comic' && status === 422) return 'No scene matches that. Try the names of the people and a place, or pick from the scenes.';
	if (ctx === 'comic' && status === 502) return "We couldn't pick a scene this time. Try again or choose one from Scenes.";
	if (status === 409) {
		if (detail?.includes('finished extraction')) return 'This book is still being read. Comics and portraits open once portraits start.';
		if (ctx === 'edit') return 'Wait for this portrait to finish, then edit it.';
		return detail ?? 'Not possible right now. Try again in a moment.';
	}
	if (detail) return detail;
	if (status === 404) return 'This no longer exists.';
	if (status === 400) return 'The request was not valid.';
	return 'Something went wrong on the server. Try again.';
}
