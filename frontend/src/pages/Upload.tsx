import { useRef, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { Bottle, Climb, Icon, Mark } from '../art/Art';
import { useUploadBook } from '../api/hooks';
import { errorMessage } from '../lib/status';
import { ErrorLine, Note } from '../components/ui';

const MAX_BYTES = 50 * 1024 * 1024;
const EXT = /\.(epub|fb2|txt)$/i;

const sizeLabel = (bytes: number) => (bytes > 1024 * 1024 ? `${(bytes / 1024 / 1024).toFixed(1)} MB` : `${Math.max(1, Math.round(bytes / 1024))} KB`);

function checkFile(f: File): string | null {
	if (!EXT.test(f.name)) return "We can't read this file. Use EPUB, FB2 or UTF-8 TXT.";
	if (f.size > MAX_BYTES) return 'This book is over 50 MB. Try a version without images.';
	return null;
}

export default function Upload() {
	const [file, setFile] = useState<File | null>(null);
	const [problem, setProblem] = useState<string | null>(null);
	const [over, setOver] = useState(false);
	const input = useRef<HTMLInputElement>(null);
	const upload = useUploadBook();
	const navigate = useNavigate();

	const pick = (f: File | undefined) => {
		if (!f) return;
		upload.reset();
		setFile(f);
		setProblem(checkFile(f));
	};

	const send = () => {
		if (!file || problem) return;
		upload.mutate(file, { onSuccess: (book) => navigate(`/books/${book.id}`) });
	};

	return (
		<>
			<header className="topbar">
				<Link className="btn btn--ghost btn--icon" to="/" aria-label="Back to shelf"><Icon name="back" /></Link>
				<Link className="brand" to="/"><Mark />highlight</Link>
			</header>
			<main className="main" style={{ margin: '0 auto', maxWidth: 720 }}>
				<h1>Upload a book</h1>
				<p className="soft">We read it twice, once for the people and once for the scenes, then draw portraits of the main characters.</p>
				<label
					className={`dropzone${over ? ' is-over' : ''}`}
					onDragOver={(e) => { e.preventDefault(); setOver(true); }}
					onDragLeave={() => setOver(false)}
					onDrop={(e) => { e.preventDefault(); setOver(false); pick(e.dataTransfer.files[0]); }}
				>
					<input ref={input} type="file" className="vh" accept=".epub,.fb2,.txt" onChange={(e) => pick(e.target.files?.[0])} />
					<Bottle />
					<strong>Drop a book into the bottle</strong>
					<span className="soft">EPUB, FB2 or UTF-8 TXT, up to 50 MB</span>
					<span className="btn btn--primary btn--sm">Choose file</span>
				</label>

				{file && (
					<div className="note" style={{ marginTop: 20 }}>
						<Icon name="scenes" />
						<div style={{ flex: 1 }}>
							<b>{file.name}</b>
							<p>{sizeLabel(file.size)}{problem ? '' : ' · ready to upload'}</p>
							{problem && <ErrorLine>{problem}</ErrorLine>}
							{upload.isError && <ErrorLine>{errorMessage(upload.error, 'upload')}</ErrorLine>}
						</div>
						<button className="btn btn--primary" onClick={send} disabled={!!problem || upload.isPending}>
							{upload.isPending ? 'Uploading…' : 'Upload book'}
						</button>
					</div>
				)}
				{upload.isPending && <Note title="Reading the file">Large EPUBs take a few seconds to unpack.</Note>}

				<h2 style={{ marginTop: 40 }}>What happens next</h2>
				<div className="card card--flat climb">
					<Climb step={0} />
					<ol>
						<li data-state="now">Book received · instantly</li>
						<li>Meeting the characters · 1–2 min</li>
						<li>Mapping scenes and places · 1–3 min</li>
						<li>Drawing portraits · the book opens now</li>
						<li>Lamp lit</li>
					</ol>
				</div>
			</main>
		</>
	);
}
