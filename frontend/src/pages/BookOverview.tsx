import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { Climb, Icon } from '../art/Art';
import { useCharacters, useComics, useCreateComic, useDeleteBook, useScenes, useSetting } from '../api/hooks';
import { useBookContext } from '../components/BookLayout';
import { ArchiveButton } from '../components/ArchiveButton';
import { ComicThumb, comicTitle } from '../components/ComicThumb';
import { pickedSceneState } from '../components/SceneAlternatives';
import { ConfirmSheet, ErrorLine, Note, PanelCountField, Porthole, Tag, useToast } from '../components/ui';
import { capitalize, languageName, shortName } from '../lib/format';
import { BOOK_STATUS, BOOK_STEPS, COMIC_STATUS, errorMessage } from '../lib/status';
import { BookProgress } from './Shelf';

function Composer({ bookId, examples }: { bookId: number; examples: string[] }) {
	const [prompt, setPrompt] = useState('');
	const [panels, setPanels] = useState<number | null>(null);
	const navigate = useNavigate();
	const create = useCreateComic(bookId);
	const canSubmit = !!prompt.trim() && !create.isPending;
	const go = () => {
		if (!canSubmit) return;
		create.mutate(
			{ prompt: prompt.trim(), ...(panels != null ? { panelCount: panels } : {}) },
			{ onSuccess: (res) => navigate(`/books/${bookId}/comics/${res.comic.id}`, { state: pickedSceneState(res.alternatives) }) },
		);
	};
	return (
		<section className="card card--lit composer">
			<div>
				<h2 style={{ margin: 0 }}>What moment should we draw?</h2>
				<p className="soft" style={{ margin: '4px 0 0' }}>Describe it in your words. We find the scene and turn it into a short comic.</p>
			</div>
			<div className="field">
				<label className="vh" htmlFor="moment">Moment</label>
				<textarea className="input" id="moment" maxLength={500} placeholder={examples[0] ?? 'The first meeting of the two heroes'} value={prompt}
					onChange={(e) => setPrompt(e.target.value)}
					onKeyDown={(e) => { if (e.key === 'Enter' && (e.metaKey || e.ctrlKey)) go(); }} />
			</div>
			{examples.length > 0 && (
				<div className="examples">
					{examples.map((ex) => <button key={ex} type="button" onClick={() => setPrompt(ex)}>{ex}</button>)}
				</div>
			)}
			<PanelCountField value={panels} onChange={setPanels} />
			<div className="row">
				<button className="btn btn--lamp" disabled={!canSubmit} onClick={go}>
					<Icon name="sparkle" />{create.isPending ? 'Finding the scene…' : 'Find the scene'}
				</button>
				<Link to={`/books/${bookId}/scenes`}>or pick from the scenes</Link>
			</div>
			{create.isError && <ErrorLine>{errorMessage(create.error, 'comic')}</ErrorLine>}
		</section>
	);
}

function Extracting({ book }: { book: ReturnType<typeof useBookContext>['book'] }) {
	const st = BOOK_STATUS[book.status];
	const failed = book.status === 'FAILED';
	return (
		<section className="card climb" style={{ marginTop: 'var(--s5)' }}>
			<Climb step={st.step} failed={failed} />
			<div className="stack">
				<ol>
					{BOOK_STEPS.map((label, i) => (
						<li key={label} data-state={i < st.step ? 'done' : i === st.step ? (failed ? 'failed' : 'now') : undefined}>{label}</li>
					))}
				</ol>
				<BookProgress book={book} />
				{failed ? (
					<>
						{book.errorMessage && <ErrorLine>{book.errorMessage}</ErrorLine>}
						<p className="soft small" style={{ margin: 0 }}>{st.help}</p>
					</>
				) : (
					<p className="soft small" style={{ margin: 0 }}>{st.help}</p>
				)}
			</div>
		</section>
	);
}

export default function BookOverview() {
	const { book, usable, readOnly } = useBookContext();
	const characters = useCharacters(book.id, usable);
	const scenes = useScenes(book.id, false, usable);
	const setting = useSetting(book.id, usable);
	const comics = useComics(book.id, usable);
	const del = useDeleteBook();
	const navigate = useNavigate();
	const [confirm, setConfirm] = useState(false);
	const [toast, showToast] = useToast();
	const st = BOOK_STATUS[book.status];
	const lang = languageName(book.language);

	const cast = characters.data ?? [];
	const examples = cast.length >= 2
		? [`First meeting of ${shortName(cast[0].canonicalName)} and ${shortName(cast[1].canonicalName)}`]
		: [];
	const sceneById = new Map((scenes.data ?? []).map((s) => [s.id, s]));

	return (
		<>
			<div className="book-head">
				<div>
					<h1 lang={book.language ?? undefined}>{book.title}</h1>
					<div className="row">
						{book.author && <span className="soft">{book.author}</span>}
						<Tag className={st.tag} icon={book.status === 'READY' ? 'check' : undefined}>{st.label}</Tag>
						{lang && <Tag>{lang}</Tag>}
					</div>
				</div>
				<div className="row">
					<ArchiveButton book={book} onDone={showToast} />
					<button className="btn btn--sm btn--danger" onClick={() => setConfirm(true)}><Icon name="trash" /><span>Delete</span></button>
				</div>
			</div>

			{readOnly && (
				<div style={{ marginBottom: 'var(--s5)' }}>
					<Note icon="buoy" title="This book is in the archive">You can read and look at everything. Return it to the shelf to make comics or change anything.</Note>
				</div>
			)}

			{book.status === 'READY' && book.errorMessage && (
				<Note kind="warn" title="Almost everything worked">{book.errorMessage}</Note>
			)}

			{!usable && <Extracting book={book} />}

			{usable && (
				<>
					{book.status === 'GENERATING_CHARACTERS' && (
						<div style={{ marginBottom: 'var(--s5)' }}>
							<Note kind="warn" icon="brush" title="Drawing portraits">{st.help}</Note>
						</div>
					)}
					{!readOnly && <Composer bookId={book.id} examples={examples} />}

					<section style={{ marginTop: readOnly ? 0 : 'var(--s6)' }}>
						<div className="section-head">
							<h2>Cast</h2>
							<Link to="cast">All {cast.length}</Link>
						</div>
						<div className="cast-row">
							{cast.slice(0, 12).map((c) => (
								<Link key={c.id} className="cast-chip" to={`cast/${c.id}`}>
									<Porthole portraitId={c.portraitId} name={c.canonicalName} size={64} />
									{shortName(c.canonicalName)}
								</Link>
							))}
						</div>
					</section>

					<div className="two">
						<section className="card">
							<div className="card__kicker"><Icon name="world" />World</div>
							{setting.data ? (
								<>
									<h3>{setting.data.period ?? setting.data.genre ?? 'The world of the book'}</h3>
									<p className="soft" style={{ fontSize: 15 }}>{setting.data.promptLine}</p>
									<div className="row">
										{setting.data.period && (
											<Tag className={setting.data.periodSource === 'CITED' ? 'tag--ok' : 'tag--inferred'} icon={setting.data.periodSource === 'CITED' ? 'check' : 'sparkle'}>
												{setting.data.periodSource === 'CITED' ? 'Period cited' : 'Period inferred'}
											</Tag>
										)}
										<Tag>{capitalize(setting.data.realism)}</Tag>
									</div>
									<Link to="world" className="small" style={{ display: 'inline-block', marginTop: 12 }}>Places and clues</Link>
								</>
							) : (
								<p className="soft">{setting.isPending ? 'Loading…' : 'The setting is not described yet.'}</p>
							)}
						</section>
						<section className="card">
							<div className="card__kicker"><Icon name="comics" />Latest comics</div>
							{(comics.data ?? []).slice(0, 3).map((c) => {
								const scene = c.sceneId ? sceneById.get(c.sceneId) : undefined;
								return (
									<Link key={c.id} className="mini-comic" to={`comics/${c.id}`}>
										<ComicThumb comic={c} />
										<div>
											<b>{comicTitle(c, scene?.location?.name)}</b>
											<Tag className={COMIC_STATUS[c.status].tag}>{COMIC_STATUS[c.status].label}</Tag>
										</div>
									</Link>
								);
							})}
							{comics.data?.length === 0 && <p className="soft" style={{ margin: 0 }}>No comics yet.{!readOnly && ' Describe a moment above.'}</p>}
						</section>
					</div>
				</>
			)}

			<ConfirmSheet
				open={confirm}
				title="Delete this book?"
				confirmLabel="Delete book"
				busy={del.isPending}
				onClose={() => setConfirm(false)}
				onConfirm={() => del.mutate(book.id, { onSuccess: () => navigate(readOnly ? '/archive' : '/') })}
			>
				<p>“{book.title}” {readOnly ? 'leaves the archive' : 'goes off the shelf'} with its characters, scenes, portraits and comics. This can't be undone.</p>
				{del.isError && <ErrorLine>{errorMessage(del.error)}</ErrorLine>}
			</ConfirmSheet>
			{toast}
		</>
	);
}
