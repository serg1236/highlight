import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { createBrowserRouter, RouterProvider, ScrollRestoration, Outlet } from 'react-router-dom';
import { ApiError } from './api/client';
import { IconSprite } from './art/Art';
import BookLayout from './components/BookLayout';
import Archive from './pages/Archive';
import Shelf from './pages/Shelf';
import Upload from './pages/Upload';
import BookOverview from './pages/BookOverview';
import Cast from './pages/Cast';
import CharacterPage from './pages/Character';
import Scenes from './pages/Scenes';
import World from './pages/World';
import Comics from './pages/Comics';
import ComicReader from './pages/ComicReader';
import NotFound from './pages/NotFound';
import './styles/tokens.css';
import './styles/components.css';
import './styles/app.css';

const queryClient = new QueryClient({
	defaultOptions: {
		queries: {
			staleTime: 10_000,
			refetchOnWindowFocus: false,
			// 4xx answers are final; only retry network and server errors.
			retry: (count, err) => count < 2 && !(err instanceof ApiError && err.status >= 400 && err.status < 500),
		},
	},
});

const Root = () => (
	<>
		<IconSprite />
		<Outlet />
		<ScrollRestoration />
	</>
);

const router = createBrowserRouter([
	{
		element: <Root />,
		children: [
			{ path: '/', element: <Shelf /> },
			{ path: '/archive', element: <Archive /> },
			{ path: '/upload', element: <Upload /> },
			{
				path: '/books/:bookId',
				element: <BookLayout />,
				children: [
					{ index: true, element: <BookOverview /> },
					{ path: 'cast', element: <Cast /> },
					{ path: 'cast/:characterId', element: <CharacterPage /> },
					{ path: 'scenes', element: <Scenes /> },
					{ path: 'world', element: <World /> },
					{ path: 'comics', element: <Comics /> },
					{ path: 'comics/:comicId', element: <ComicReader /> },
				],
			},
			{ path: '*', element: <NotFound /> },
		],
	},
]);

createRoot(document.getElementById('root')!).render(
	<StrictMode>
		<QueryClientProvider client={queryClient}>
			<RouterProvider router={router} />
		</QueryClientProvider>
	</StrictMode>,
);
