import { useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import { Bottle, Climb, Gulls, Icon, Lighthouse, Mark, Waves } from '../art/Art';
import { FINAL, useBooks } from '../api/hooks';
import type { Book } from '../api/types';
import { languageName } from '../lib/format';
import { BOOK_STATUS, errorMessage } from '../lib/status';
import { ErrorLine, Loading, Meter, Note, Tag } from '../components/ui';

const PAINTS = ['--paint-overview', '--paint-world', '--paint-scenes', '--paint-cast', '--paint-comics'];

export function BookProgress({ book }: { book: Book }) {
	if (book.status !== 'EXTRACTING_CHARACTERS' && book.status !== 'EXTRACTING_SCENES') return null;
	const total = book.chunksTotal ?? 0;
	return (
		<>
			<Meter value={book.chunksDone} max={total} label="Reading progress" />
			<span className="soft small">Part {Math.min(book.chunksDone + 1, total)} of {total} · {BOOK_STATUS[book.status].label.toLowerCase()}</span>
		</>
	);
}

function BookCard({ book }: { book: Book }) {
	const st = BOOK_STATUS[book.status];
	const lang = languageName(book.language);
	return (
		<Link className="card card--link book" to={`/books/${book.id}`}>
			<div className="book__cover" style={{ '--paint': `var(${PAINTS[book.id % PAINTS.length]})` } as React.CSSProperties}>
				<Climb step={st.step} failed={book.status === 'FAILED'} />
				<b lang={book.language ?? undefined}>{book.title}</b>
				{book.author && <span>{book.author}</span>}
			</div>
			<div className="book__body">
				<div className="row">
					<Tag className={st.tag}>{st.label}</Tag>
					{lang && <Tag>{lang}</Tag>}
				</div>
				<BookProgress book={book} />
				{book.status === 'FAILED' ? (
					<>
						{book.errorMessage && <ErrorLine>{book.errorMessage}</ErrorLine>}
						<span className="soft">Upload the book again to retry.</span>
					</>
				) : (
					<span className="soft">{book.chapterCount} chapters · {book.format}</span>
				)}
			</div>
		</Link>
	);
}

export default function Shelf() {
	const books = useBooks();
	const [q, setQ] = useState('');
	const list = useMemo(() => {
		const needle = q.trim().toLowerCase();
		return (books.data ?? []).filter((b) => !needle || `${b.title} ${b.author ?? ''}`.toLowerCase().includes(needle));
	}, [books.data, q]);
	const working = (books.data ?? []).filter((b) => !FINAL.has(b.status)).length;
	const count = books.data?.length ?? 0;
	const latest = books.data?.[0];

	const lede = count === 0
		? 'Your shelf is empty. Drop a novel into the bottle and we will meet its people and light up its scenes.'
		: `${count} ${count === 1 ? 'book' : 'books'} on your shelf.${working ? ` ${working === 1 ? 'One is' : `${working} are`} still being read, and the beam keeps turning until it's done.` : ''}`;

	return (
		<>
			<header className="topbar">
				<Link className="brand" to="/"><Mark />highlight</Link>
				<Link className="btn btn--primary" style={{ marginLeft: 'auto' }} to="/upload"><Icon name="upload" /><span>Upload book</span></Link>
			</header>
			<section className="harbour">
				<div className="harbour__grid">
					<div className="harbour__text">
						<h1 className="display">Which story tonight?</h1>
						<p>{lede}</p>
					</div>
					<div className="harbour__art">
						<Lighthouse state={count === 0 ? 'off' : 'lit'} beam={working > 0} label="Lighthouse" />
						<Gulls className="gulls" />
					</div>
					<nav className="harbour__signs" aria-label="Main">
						<ul className="signpost signpost--center">
							<li><a className="sign s-overview" aria-current="page" href="#shelf"><Icon name="shelf" />Your shelf</a></li>
							<li><Link className="sign sign--back" to="/upload"><Icon name="bottle" />Upload a book</Link></li>
							{latest && <li><Link className="sign" to={`/books/${latest.id}`}><Icon name="scenes" />Latest book</Link></li>}
						</ul>
					</nav>
				</div>
				<Waves className="harbour__waves" />
			</section>
			<main className="main" style={{ margin: '0 auto' }} id="shelf">
				<div className="section-head">
					<h2>Your shelf</h2>
					{count > 3 && (
						<div className="field search" style={{ width: 'min(320px,100%)' }}>
							<label className="vh" htmlFor="q">Search books</label>
							<Icon name="spyglass" />
							<input id="q" className="input" placeholder="Search books" value={q} onChange={(e) => setQ(e.target.value)} />
						</div>
					)}
				</div>
				{books.isPending && <Loading />}
				{books.isError && <Note kind="bad" title="We can't open the shelf">{errorMessage(books.error)}</Note>}
				<div className="grid" style={{ '--min': '250px' } as React.CSSProperties}>
					{list.map((b) => <BookCard key={b.id} book={b} />)}
					<Link className="card book--add" to="/upload">
						<Bottle />
						<b style={{ font: '20px var(--font-display)' }}>Add a book</b>
						<span className="soft small">EPUB, FB2 or TXT</span>
					</Link>
				</div>
			</main>
		</>
	);
}
