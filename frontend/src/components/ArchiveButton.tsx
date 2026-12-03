import { Icon } from '../art/Art';
import { canArchive, useArchiveBook } from '../api/hooks';
import type { Book } from '../api/types';
import { errorMessage } from '../lib/status';

/** Archives a book, or returns an archived one to the shelf; nothing while the book is still being read. */
export function ArchiveButton({ book, className = '', onDone }: {
	book: Book; className?: string; onDone: (message: string, kind: 'ok' | 'bad') => void;
}) {
	const move = useArchiveBook();
	const archived = book.archivedAt != null;
	if (!archived && !canArchive(book)) return null;
	const label = archived ? 'Return to shelf' : 'Archive';
	// Awaited, because a card is gone from its list before callbacks passed to mutate() would run.
	const go = async () => {
		try {
			await move.mutateAsync({ bookId: book.id, archived: !archived });
			onDone(archived ? `“${book.title}” is back on your shelf.` : `“${book.title}” is in the archive.`, 'ok');
		} catch (e) {
			onDone(errorMessage(e), 'bad');
		}
	};
	return (
		<button type="button" className={`btn btn--sm ${className}`} onClick={go} disabled={move.isPending} aria-label={`${label}: ${book.title}`}>
			<Icon name={archived ? 'shelf' : 'buoy'} /><span>{label}</span>
		</button>
	);
}
