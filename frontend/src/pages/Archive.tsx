import { BookShelf } from './Shelf';

/** The shelf of archived, read-only books. */
export default function Archive() {
	return <BookShelf key="archive" archived />;
}
