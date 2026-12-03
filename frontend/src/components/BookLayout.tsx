import { useEffect } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { Link, Outlet, useLocation, useOutletContext, useParams } from 'react-router-dom';
import { Icon, Mark } from '../art/Art';
import { isBookUsable, useBook, useCharacters, useComics, useScenes } from '../api/hooks';
import type { Book } from '../api/types';
import { errorMessage } from '../lib/status';
import { Empty, Loading } from './ui';

interface Section { path: string; key: string; icon: string; label: string; count?: number }

export interface BookContext {
	book: Book;
	usable: boolean;
	/** The book is archived: it can be looked at, not changed. */
	readOnly: boolean;
}
export const useBookContext = () => useOutletContext<BookContext>();

/** Which signpost section a path belongs to, and where its back arrow leads. */
function routeInfo(pathname: string, base: string, home: string): { section: string; back: string } {
	const rest = pathname.slice(base.length).replace(/^\//, '');
	const [first, second] = rest.split('/');
	if (!first) return { section: 'overview', back: home };
	if (first === 'cast') return { section: 'cast', back: second ? `${base}/cast` : base };
	if (first === 'comics') return { section: 'comics', back: second ? `${base}/comics` : base };
	return { section: first, back: base };
}

export default function BookLayout() {
	const bookId = Number(useParams().bookId);
	const { pathname } = useLocation();
	const bookQ = useBook(bookId);
	const book = bookQ.data;
	const usable = isBookUsable(book);
	const characters = useCharacters(bookId, usable);
	const scenes = useScenes(bookId, false, usable);
	const comics = useComics(bookId, usable);

	// While portraits are drawn the book keeps changing (cost, status); refresh the cast so new faces show up.
	const qc = useQueryClient();
	useEffect(() => {
		if (usable) qc.invalidateQueries({ queryKey: ['characters', bookId] });
	}, [qc, bookId, usable, book?.status, book?.updatedAt]);

	const base = `/books/${bookId}`;
	const readOnly = book?.archivedAt != null;
	const home = readOnly ? '/archive' : '/';
	const { section, back } = routeInfo(pathname, base, home);
	const sections: Section[] = [
		{ path: base, key: 'overview', icon: 'lighthouse', label: 'Overview' },
		{ path: `${base}/cast`, key: 'cast', icon: 'cast', label: 'Cast', count: characters.data?.length },
		{ path: `${base}/scenes`, key: 'scenes', icon: 'scenes', label: 'Scenes', count: scenes.data?.length },
		{ path: `${base}/world`, key: 'world', icon: 'world', label: 'World' },
		{ path: `${base}/comics`, key: 'comics', icon: 'comics', label: 'Comics', count: comics.data?.length },
	];

	let body: React.ReactNode;
	if (bookQ.isPending) body = <Loading />;
	else if (bookQ.isError || !book) {
		body = (
			<Empty title="We can't find this book" state="failed" action={<Link className="btn btn--primary" to="/">Back to the shelf</Link>}>
				{errorMessage(bookQ.error)}
			</Empty>
		);
	} else if (!usable && section !== 'overview') {
		body = (
			<Empty title="Still reading this book" action={<Link className="btn" to={base}>See progress</Link>}>
				Cast, scenes, world and comics open once the portraits start.
			</Empty>
		);
	} else body = <Outlet context={{ book, usable, readOnly } satisfies BookContext} />;

	return (
		<>
			<div className="app">
				<nav className="rail" aria-label="Book">
					<Link className="brand" to="/"><Mark />highlight</Link>
					<ul className="signpost">
						<li><Link className="sign sign--back" to={home}><Icon name="back" />{readOnly ? 'Archive' : 'Shelf'}</Link></li>
						{sections.map((s) => (
							<li key={s.key}>
								<Link
									className={`sign s-${s.key}`}
									to={s.path}
									aria-current={section === s.key ? 'page' : undefined}
									aria-disabled={!usable && s.key !== 'overview' ? true : undefined}
								>
									<Icon name={s.icon} />
									{s.label}
									{s.count !== undefined && <span className="sign__count">{s.count}</span>}
								</Link>
							</li>
						))}
					</ul>
				</nav>
				<div>
					<header className="topbar mobile-only">
						<Link className="btn btn--ghost btn--icon" to={back} aria-label="Back"><Icon name="back" /></Link>
						<span className="topbar__title">{book?.title ?? 'Book'}</span>
					</header>
					<main className="main">{body}</main>
				</div>
			</div>
			<nav className="tabbar" aria-label="Book sections">
				{sections.map((s) => (
					<Link key={s.key} to={s.path} className={`s-${s.key}`} aria-current={section === s.key ? 'page' : undefined}>
						<Icon name={s.icon} />
						<span>{s.label}</span>
					</Link>
				))}
			</nav>
		</>
	);
}
