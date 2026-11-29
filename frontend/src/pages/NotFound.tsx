import { Link } from 'react-router-dom';
import { Empty } from '../components/ui';

export default function NotFound() {
	return (
		<main className="main" style={{ margin: '0 auto', maxWidth: 560 }}>
			<Empty title="Nothing here" action={<Link className="btn btn--primary" to="/">Back to the shelf</Link>}>
				This page drifted out to sea.
			</Empty>
		</main>
	);
}
