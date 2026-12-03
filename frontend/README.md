# highlight frontend

React app for the highlight backend. You upload a novel, explore its cast, scenes and world, and turn a moment into a
short comic. You letter the comic yourself: move the speech bubbles, change their words, aim their tails, then download
the whole comic as one PNG.

The look follows the design system in [`design/`](design/README.md). `src/styles/tokens.css` and
`src/styles/components.css` are copies of the design files; screen-level styles are in `src/styles/app.css`.

## Stack

Vite 5, React 18, TypeScript, React Router 6, TanStack Query 5, Vitest. No UI kit and no CSS framework.

## Prerequisites

- Node.js 20 or newer (`.nvmrc` pins 24: run `nvm use`).
- The backend running on `http://localhost:8080` (see [`backend/README.md`](../backend/README.md)). The endpoints are
  described in [`backend/API.md`](../backend/API.md).

## Run

```bash
npm install
npm run dev        # http://localhost:5173, /api is proxied to the backend
```

| Variable           | Where                | Default                 | Meaning                                                                                   |
|--------------------|----------------------|-------------------------|-------------------------------------------------------------------------------------------|
| `API_PROXY_TARGET` | dev server only      | `http://localhost:8080` | Where `npm run dev` proxies `/api`.                                                        |
| `VITE_API_BASE`    | build time           | empty (same origin)     | API origin when the app is not served from the same origin as the API. The backend has no CORS, and the comic download needs images it may read from a canvas, so prefer serving both from one origin (or a reverse proxy). |

## Build and test

```bash
npm test           # unit tests (bubble layout, shape, text wrapping, export layout, portrait slots)
npm run build      # type-check and build into dist/
npm run preview    # serve dist/ locally
```

## Screens

| Route                                  | Screen                                                                                       |
|----------------------------------------|----------------------------------------------------------------------------------------------|
| `/`                                    | Shelf: books with their reading progress (polls while a book is being read).                 |
| `/archive`                             | Archive: the same harbour with the archived books, opened by the buoy. Its books are read-only: no comics, redraws, lettering, portrait or voice changes until they return to the shelf. |
| `/upload`                              | Upload an EPUB, FB2 or UTF-8 TXT (up to 50 MB).                                              |
| `/books/:id`                           | Overview: progress while reading, then the "what moment should we draw?" composer (with the panel count), cast, world and latest comics. Submitting starts the comic and opens it. |
| `/books/:id/cast`, `/cast/:characterId`| Cast and a character: portraits by point in the story, versions, edits, cited observations.  |
| `/books/:id/scenes`                    | Scenes in reading order, with a dialog-only filter and search; "Make comic" starts a comic from a scene and opens it. |
| `/books/:id/world`                     | Setting, clues and places.                                                                    |
| `/books/:id/comics`                    | Comics list, newest first.                                                                    |
| `/books/:id/comics/:comicId`           | Comic reader: lettering editor, panel redraws, download.                                     |

Async work (book extraction, portraits, comics, panel redraws) is polled every 3 s until it reaches a final status.

## Lettering and download

Panel images come without text. For each panel image that has a `bubbleArea`, the reader stacks one bubble per dialog
line inside that area. Then:

- drag a bubble to move it, or use the arrow keys (Shift for bigger steps);
- click a bubble (or press Enter) to change its words; click outside or press Esc to finish;
- drag the yellow knob at the tail tip, or focus it and use the arrow keys, to aim the tail at the speaker;
- drag the square handle at the bubble's bottom-right corner, or focus it and use the arrow keys, to resize it. The
  lettering keeps its size and re-wraps, and the bubble never gets smaller than its text;
- "Reset" on a panel puts its bubbles (including their size) and words back.

When a panel has no `bubbleArea`, its lines go in an editable caption strip under the image instead.

**Download** renders the comic on a canvas: a title header, then the panels in the same 6-track grid as the screen,
with your bubbles and caption strips. The bubble outline is one SVG path shared by the screen and the canvas, and both
wrap text the same way, so the PNG matches what you see. It is 2400 px wide, scaled down only when it would pass the
browser's canvas size limit.

Lettering changes stay in memory only: comics can't be updated on the server yet, so a reload or a new panel version
starts over.

While a panel is drawn again, its picture gives way to the same loader as the first drawing. If the new version fails,
the previous picture and its lettering come back. A download made meanwhile still uses the previous picture.

## Layout

```
src/
  api/        types (from backend/API.md), fetch client, TanStack Query hooks with polling
  art/        icons and illustrations ported from design/illustrations.js
  comic/      bubble model, shape, text layout, bubble editor, panel, PNG export
  components/ book layout (signpost rail, tab bar), shared UI pieces
  lib/        status wording, formatting, portrait slots
  pages/      one file per screen
```
