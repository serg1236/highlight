# Highlight Backend — HTTP API for the frontend

This document describes every endpoint the frontend can call: requests, response shapes, status codes, errors and the
asynchronous lifecycles (book extraction, portraits, comics) the UI has to poll.

---

## 1. Basics

| Topic          | Value                                                                                                     |
|----------------|-----------------------------------------------------------------------------------------------------------|
| Base URL       | `http://localhost:8080` by default. Every endpoint lives under `/api`.                                    |
| Auth           | None. All endpoints are public.                                                                           |
| CORS           | Not configured. Serve the frontend from the same origin or proxy `/api` through the dev server.           |
| Request body   | `application/json` (except the book upload, which is `multipart/form-data`).                              |
| Response body  | `application/json`; errors are `application/problem+json` (see [Errors](#3-errors)); images are binary.  |
| IDs            | Integers (`int64`). Treat them as opaque numbers.                                                         |
| Timestamps     | ISO-8601 UTC strings, e.g. `"2026-11-29T13:46:02.512834Z"`.                                               |
| Money          | JSON numbers in USD with up to 6 decimals, e.g. `0.031245`.                                               |
| Nulls          | Nullable fields are always present and set to `null`; they are never omitted.                            |
| Lists          | Never `null` unless stated otherwise; an empty result is `[]`.                                            |
| Pagination     | None. List endpoints return everything.                                                                   |
| Image URLs     | DTOs contain **relative** paths (`/api/...`). Prefix them with the API origin when not same-origin.       |

### Text offsets

Many objects carry `startOffset` / `endOffset` (or `firstOffset`, `sourceStart` / `sourceEnd`, `storyOffset`). They are
**character positions in the full book text**: 0-based, `start` inclusive, `end` exclusive, counted in UTF-16 code units
(the same as JavaScript string indices). They let the UI order things along the story or ask "what does this character
look like at position N". Offsets are `null` when the source quote could not be located in the book text.

> The API does **not** expose the book text or the chapter list. `chapterId` values are references only; there is no
> endpoint to resolve them.

---

## 2. Async jobs and polling

Three kinds of work run in the background. The API answers `202 Accepted` with the object in its initial status; the UI
polls a `GET` endpoint until the status is final.

| Job              | Started by                                                     | Poll                                   | Final statuses   |
|------------------|----------------------------------------------------------------|----------------------------------------|------------------|
| Book extraction  | `POST /api/books`                                              | `GET /api/books/{bookId}`              | `READY`, `FAILED` |
| Portrait         | `POST /api/characters/{id}/portraits`, `POST /api/portraits/{id}/edits` | `GET /api/characters/{id}/portraits` | `READY`, `FAILED` |
| Comic            | `POST /api/books/{id}/comics`                                  | `GET /api/comics/{comicId}`            | `READY`, `FAILED` |
| Panel image      | `POST /api/panels/{panelId}/images`                            | `GET /api/comics/{comicId}`            | `READY`, `FAILED` |

Recommended polling interval: 2–5 s. Book extraction takes minutes; a comic takes one to several minutes; a portrait
tens of seconds.

**Server restarts:** anything in progress when the server restarts is marked `FAILED` with an `errorMessage` such as
`"Extraction was interrupted by an application restart"`. Nothing resumes automatically.

---

## 3. Errors

### 3.1 Application errors (Problem Details, RFC 9457)

Errors raised by the application have `Content-Type: application/problem+json`:

```json
{
  "type": "about:blank",
  "title": "Conflict",
  "status": 409,
  "detail": "Book 12 is EXTRACTING_SCENES; comics need a finished extraction",
  "instance": "/api/books/12/comics"
}
```

`detail` is a human-readable English message that can be shown to the user as is.

| Status | `title`                | When                                                                                        |
|--------|------------------------|---------------------------------------------------------------------------------------------|
| 400    | Bad Request            | Unsupported or unreadable book file.                                                        |
| 404    | Not Found              | Book, character, scene, portrait, comic, panel or image does not exist (or has no image yet). |
| 409    | Conflict               | The resource is in the wrong state for the action (see each endpoint).                      |
| 413    | Content Too Large      | Upload is larger than the limit (50 MB by default). `detail`: `"The uploaded file is too large"`. |
| 422    | Unprocessable Content  | A comic prompt matched no scene of the book.                                                |
| 502    | Bad Gateway            | The AI model failed while picking a scene for a comic prompt. Retry later.                  |

### 3.2 Framework errors (validation, malformed requests)

Bean-validation failures, missing parameters, malformed JSON, wrong types in the path (`/api/books/abc`), unknown routes,
wrong HTTP method or content type are answered by the framework with this shape (`Content-Type: application/json`):

```json
{
  "timestamp": "2026-11-29T13:46:02.512+00:00",
  "status": 400,
  "error": "Bad Request",
  "path": "/api/books/1/comics"
}
```

There is no per-field error list: validate inputs on the client using the constraints documented for each request.

| Status | Typical cause                                                                  |
|--------|--------------------------------------------------------------------------------|
| 400    | Constraint violated, required parameter/part missing, unparsable JSON or id.   |
| 404    | Unknown route.                                                                 |
| 405    | Wrong HTTP method.                                                             |
| 415    | Wrong `Content-Type` (e.g. JSON sent to the upload endpoint).                  |
| 500    | Unexpected server error.                                                       |

**Client rule of thumb:** branch on the HTTP status; show `detail` when present, otherwise a generic message per status.

---

## 4. Enums

| Enum                  | Values                                                                                              |
|-----------------------|-----------------------------------------------------------------------------------------------------|
| `BookFormat`          | `EPUB`, `FB2`, `TXT`                                                                                |
| `BookStatus`          | `UPLOADED`, `EXTRACTING_CHARACTERS`, `EXTRACTING_SCENES`, `GENERATING_CHARACTERS`, `READY`, `FAILED` |
| `CharacterSex`        | `MALE`, `FEMALE`, `UNDEFINED`                                                                       |
| `ObservationKind`     | `APPEARANCE`, `CLOTHING`, `ROLE`                                                                    |
| `ObservationCategory` | Appearance: `HAIR`, `EYES`, `FACE`, `SKIN`, `BUILD`, `HEIGHT`, `AGE`, `MARKS`, `OTHER` · Clothing: `OUTFIT`, `TOP`, `BOTTOM`, `OUTERWEAR`, `FOOTWEAR`, `HEADWEAR`, `ACCESSORY` · Role: `OCCUPATION`, `SOCIAL_CLASS` |
| `TimeOfDay`           | `DAWN`, `DAY`, `EVENING`, `NIGHT`, `UNKNOWN`                                                        |
| `Realism`             | `REALISTIC`, `FANTASY`, `SCIENCE_FICTION`, `SUPERNATURAL`, `MIXED`                                  |
| `EvidenceSource`      | `CITED` (stated by the text), `INFERRED`                                                            |
| `SettingClueCategory` | `PERIOD`, `REGION`, `TECHNOLOGY`, `MAGIC`, `CUSTOM`, `CLOTHING`, `ARCHITECTURE`                     |
| `PortraitKind`        | `BASE`, `LOOK`, `EDIT` (see [Portraits](#7-portraits))                                              |
| `PortraitStatus`      | `PENDING`, `GENERATING`, `READY`, `FAILED`                                                          |
| `ComicStatus`         | `PENDING`, `SCRIPTING`, `DRAWING_BACKGROUND`, `DRAWING_PANELS`, `READY`, `FAILED`                   |
| `ImageStatus`         | `PENDING`, `GENERATING`, `READY`, `FAILED` (comic background plates and panel images)                     |
| `PanelShot`           | `ESTABLISHING`, `WIDE`, `MEDIUM`, `CLOSE_UP`, `OVER_THE_SHOULDER`                                   |
| `PanelAspect`         | `SQUARE` (1:1), `PORTRAIT` (3:4), `LANDSCAPE` (4:3), `WIDE` (16:9)                                  |

---

## 5. Books

### 5.1 Book lifecycle

```
UPLOADED ──► EXTRACTING_CHARACTERS ──► EXTRACTING_SCENES ──► GENERATING_CHARACTERS ──► READY
    │                 │                        │
    └─────────────────┴────────────────────────┴──► FAILED
```

| Status                  | Meaning for the UI                                                                                      |
|-------------------------|---------------------------------------------------------------------------------------------------------|
| `UPLOADED`              | Parsed and stored; extraction is queued. `chunksTotal` is `null`.                                       |
| `EXTRACTING_CHARACTERS` | First pass. Progress = `chunksDone / chunksTotal`.                                                       |
| `EXTRACTING_SCENES`     | Second pass. Same progress counter keeps growing (`chunksTotal` covers both passes).                    |
| `GENERATING_CHARACTERS` | Extraction is complete; base portraits of the main characters are being drawn. **The book is usable**: characters, scenes, locations, setting, portraits and comics are all available. |
| `READY`                 | Everything finished. `errorMessage` may still be set as a **warning** (e.g. some portraits failed).     |
| `FAILED`                | Extraction failed; see `errorMessage`. There is no retry endpoint — delete and upload again.            |

Characters, scenes, locations and the setting are written only at the end of extraction, so before
`GENERATING_CHARACTERS` their lists are empty and the setting returns 404.

### 5.2 `Book` object

| Field              | Type             | Notes                                                                              |
|--------------------|------------------|------------------------------------------------------------------------------------|
| `id`               | number           |                                                                                    |
| `title`            | string           | From the file's metadata, else the file name without extension.                   |
| `author`           | string \| null   |                                                                                    |
| `originalFilename` | string           |                                                                                    |
| `format`           | `BookFormat`     |                                                                                    |
| `language`         | string \| null   | Language of the text, e.g. `"en"`.                                                 |
| `status`           | `BookStatus`     |                                                                                    |
| `charCount`        | number           | Length of the book text (upper bound for offsets).                                 |
| `chapterCount`     | number           |                                                                                    |
| `chunksTotal`      | number \| null   | Number of extraction steps; `null` until extraction starts.                       |
| `chunksDone`       | number           | Extraction steps finished.                                                         |
| `inputTokens`      | number           | AI usage of all work on this book (extraction, portraits, comics).                |
| `outputTokens`     | number           |                                                                                    |
| `costUsd`          | number           | Text-model cost in USD.                                                            |
| `imageCostUsd`     | number           | Image-model cost in USD (portraits and comics).                                    |
| `errorMessage`     | string \| null   | Failure reason when `FAILED`; a warning when `READY`.                              |
| `archivedAt`       | string \| null   | When the book was archived; `null` while it is on the shelf. See 5.11.             |
| `createdAt`        | string           |                                                                                    |
| `updatedAt`        | string           |                                                                                    |

```json
{
  "id": 12,
  "title": "Pride and Prejudice",
  "author": "Jane Austen",
  "originalFilename": "pride-and-prejudice.epub",
  "format": "EPUB",
  "language": "en",
  "status": "EXTRACTING_SCENES",
  "charCount": 704146,
  "chapterCount": 61,
  "chunksTotal": 46,
  "chunksDone": 19,
  "inputTokens": 1203345,
  "outputTokens": 88120,
  "costUsd": 0.164394,
  "imageCostUsd": 0,
  "errorMessage": null,
  "archivedAt": null,
  "createdAt": "2026-11-29T13:46:02.512834Z",
  "updatedAt": "2026-11-29T13:49:40.100212Z"
}
```

### 5.3 `POST /api/books` — upload a book

`Content-Type: multipart/form-data`, one part:

| Part   | Required | Notes                                                                                     |
|--------|----------|-------------------------------------------------------------------------------------------|
| `file` | yes      | `.epub`, `.fb2` or `.txt` (by file extension, case-insensitive). TXT must be UTF-8. Max 50 MB. |

Parsing happens synchronously; extraction starts in the background.

| Status | Body          | When                                                                                       |
|--------|---------------|--------------------------------------------------------------------------------------------|
| 202    | `Book`        | Accepted; `status` is `UPLOADED`. Poll `GET /api/books/{id}`.                              |
| 400    | Problem       | Unsupported extension (`"Unsupported file 'x.pdf'; expected .epub, .fb2 or .txt"`) or unreadable file (`"File is not a valid EPUB archive"`, `"TXT files must be UTF-8 encoded"`, `"The file contains no readable text"`, …). |
| 400    | Framework     | Part `file` missing.                                                                       |
| 413    | Problem       | File too large.                                                                            |
| 415    | Framework     | Not a multipart request.                                                                   |

```js
const form = new FormData();
form.append('file', fileInput.files[0]);
const res = await fetch('/api/books', { method: 'POST', body: form });
```

### 5.4 `GET /api/books` — list books

`200` → `Book[]`, newest first.

### 5.5 `GET /api/books/{bookId}` — get one book

`200` → `Book` · `404` `"Book {id} not found"`.

### 5.6 `DELETE /api/books/{bookId}` — delete a book

Deletes the book and everything derived from it (characters, scenes, portraits, comics, images). Allowed in any status.

`204` (no body) · `404` `"Book {id} not found"`.

### 5.7 `GET /api/books/{bookId}/characters` — characters

`200` → `Character[]`, ordered by first appearance (`firstOffset`, unlocated last) · `404` book not found.

**`Character`**

| Field           | Type                    | Notes                                                                         |
|-----------------|-------------------------|-------------------------------------------------------------------------------|
| `id`            | number                  |                                                                               |
| `canonicalName` | string                  | Display name.                                                                 |
| `sex`           | `CharacterSex`          |                                                                               |
| `firstOffset`   | number \| null          | First mention in the text.                                                    |
| `aliases`       | string[]                | Other names used in the book.                                                 |
| `portraitId`    | number \| null          | Newest READY **base** portrait; `null` while there is none. Image: `/api/portraits/{portraitId}/image`. |
| `observations`  | `Observation[]`         | All observations, ordered by `startOffset` (unlocated last).                  |
| `voice`         | `CharacterVoice` \| null | The voice the character speaks with in voiced comics (§8.12); `null` until it has one. |

**`Observation`** — one cited fact about the character.

| Field            | Type                   | Notes                                                                       |
|------------------|------------------------|-----------------------------------------------------------------------------|
| `id`             | number                 |                                                                             |
| `kind`           | `ObservationKind`      |                                                                             |
| `category`       | `ObservationCategory`  |                                                                             |
| `description`    | string                 | Short English description, e.g. `"dark curly hair"`.                        |
| `quote`          | string                 | Verbatim quote from the book.                                               |
| `startOffset`    | number \| null         | Position of the quote; `null` when it could not be located.                 |
| `endOffset`      | number \| null         |                                                                             |
| `chapterId`      | number \| null         |                                                                             |
| `explicitChange` | boolean                | The text describes a change (putting on / taking off a garment, etc.).      |
| `inferred`       | boolean                | Implied rather than stated (only for role and age).                         |
| `temporary`      | boolean                | Passing state (injury, wet clothes…), valid until the end of its scene.     |

```json
{
  "id": 301,
  "canonicalName": "Elizabeth Bennet",
  "sex": "FEMALE",
  "firstOffset": 4120,
  "aliases": ["Lizzy", "Eliza", "Miss Bennet"],
  "portraitId": 77,
  "observations": [
    {
      "id": 9001,
      "kind": "APPEARANCE",
      "category": "EYES",
      "description": "fine, dark eyes",
      "quote": "the beautiful expression of her dark eyes",
      "startOffset": 21877,
      "endOffset": 21918,
      "chapterId": 5,
      "explicitChange": false,
      "inferred": false,
      "temporary": false
    }
  ],
  "voice": null
}
```

### 5.8 `GET /api/books/{bookId}/scenes` — scenes

| Query param  | Type    | Default | Notes                                  |
|--------------|---------|---------|----------------------------------------|
| `dialogOnly` | boolean | `false` | `true` returns only scenes with dialog. |

`200` → `Scene[]` in reading order (`sceneIndex`) · `404` book not found.

**`Scene`**

| Field           | Type                    | Notes                                                                    |
|-----------------|-------------------------|--------------------------------------------------------------------------|
| `id`            | number                  | Use as `sceneId` when creating a comic.                                  |
| `sceneIndex`    | number                  | 0-based position in the book.                                            |
| `chapterId`     | number \| null          | Chapter the scene starts in; a scene may go on into the next chapter.    |
| `startOffset`   | number \| null          | `null` when the scene could not be located; such scenes cannot become comics (409). |
| `endOffset`     | number \| null          |                                                                          |
| `summary`       | string                  | One-paragraph English summary.                                           |
| `hasDialog`     | boolean                 |                                                                          |
| `location`      | `{ id, name }` \| null  | Refers to a `Location`.                                                  |
| `locationQuote` | string \| null          | Quote describing the place.                                              |
| `timeOfDay`     | `TimeOfDay`             |                                                                          |
| `timeMarker`    | string \| null          | Free text, e.g. `"the next morning"`.                                    |
| `timelineShift` | boolean                 | Flashback / time jump.                                                   |
| `timelineNote`  | string \| null          | Explains the shift.                                                      |
| `characters`    | `{ characterId, name, speaks }[]` | Characters present; `speaks` = they have lines.                |

### 5.9 `GET /api/books/{bookId}/locations` — locations

`200` → `Location[]` ordered by `firstOffset` · `404` book not found.

| Field               | Type           | Notes                                   |
|---------------------|----------------|-----------------------------------------|
| `id`                | number         |                                         |
| `name`              | string         |                                         |
| `visualDescription` | string \| null | Merged English description of the place. |
| `firstOffset`       | number \| null |                                         |

### 5.10 `GET /api/books/{bookId}/setting` — world setting

`200` → `Setting` · `404` `"Book {id} not found"` or `"Setting of book {id} not found"` (extraction has not produced
it yet, or failed).

| Field           | Type                 | Notes                                                       |
|-----------------|----------------------|-------------------------------------------------------------|
| `bookId`        | number               |                                                             |
| `realism`       | `Realism`            |                                                             |
| `genre`         | string \| null       |                                                             |
| `period`        | string \| null       | e.g. `"England, early 19th century"`.                       |
| `periodSource`  | `EvidenceSource`     | Whether the period is stated by the text or inferred.       |
| `region`        | string \| null       |                                                             |
| `technology`    | string \| null       |                                                             |
| `clothingNorms` | string \| null       |                                                             |
| `architecture`  | string \| null       |                                                             |
| `visualMood`    | string \| null       |                                                             |
| `promptLine`    | string               | One-line summary of the world.                              |
| `clues`         | `SettingClue[]`      | Evidence, ordered by `startOffset`.                         |

**`SettingClue`**: `id`, `category` (`SettingClueCategory`), `description`, `quote`, `startOffset`, `endOffset`,
`chapterId` (same semantics as `Observation`).

### 5.11 `POST` / `DELETE /api/books/{bookId}/archive` — archive

`POST` puts a finished book into the archive: `archivedAt` is set and the book becomes read-only. `DELETE` returns it to
the shelf. Both are idempotent; archiving an archived book keeps its first `archivedAt`. `GET /api/books` lists archived
books too.

While a book is archived, these answer `409` `"Book {id} is archived; return it to the shelf to change it"`: creating,
redrawing and deleting comics, regenerating panels, saving and resetting lettering, requesting and editing portraits,
choosing and removing voices, and giving a comic its voice. Everything can still be read and played, and the book can be
deleted. Work already running when the book was archived finishes.

`200` → `Book` · `404` `"Book {id} not found"` · `409` (`POST` only) `"Book {id} is {status}; archive it once it is READY
or FAILED"`.

---

## 6. Character state at a point in the story

### `GET /api/characters/{characterId}/state?offset={n}`

What the character looks like, wears and is at text position `n`: for each category, the latest observation that starts
at or before `n`. Temporary observations stop counting after the end of their scene; unlocated observations are ignored.

| Query param | Type   | Required | Constraint |
|-------------|--------|----------|------------|
| `offset`    | number | yes      | `>= 0`     |

| Status | Body              | When                                            |
|--------|-------------------|-------------------------------------------------|
| 200    | `CharacterState`  |                                                 |
| 400    | Framework         | `offset` missing, negative or not a number.     |
| 404    | Problem           | `"Character {id} not found"`.                   |

**`CharacterState`**

| Field           | Type            | Notes                                                        |
|-----------------|-----------------|--------------------------------------------------------------|
| `characterId`   | number          |                                                              |
| `canonicalName` | string          |                                                              |
| `sex`           | `CharacterSex`  |                                                              |
| `offset`        | number          | Echo of the request.                                         |
| `appearance`    | `Observation[]` | At most one per category, sorted in category enum order.     |
| `clothing`      | `Observation[]` | Same.                                                        |
| `role`          | `Observation[]` | Same.                                                        |

---

## 7. Portraits

A character's portraits are organised in **slots** identified by `storyOffset`:

- **`BASE`** — the master image, slot `storyOffset = 0`. Generated automatically for the main characters after
  extraction, or on request for anyone else.
- **`LOOK`** — the character at a later point in the story where the book describes a change (new outfit, injury…).
  Its `storyOffset` is the position where that look starts. Derived from the base image (`parentId`).
- **`EDIT`** — a user-prompted change of another portrait. It is the next `version` in the **same slot** as the source
  (`parentId` = source).

Within a slot, versions count up from 1. **Display rule:** for each slot, show the highest-`version` portrait whose
status is `READY`. A `FAILED` version never replaces an older READY one.

Portraits (and comics) can be requested only when the book is `GENERATING_CHARACTERS` or `READY`; otherwise `409`
`"Book {id} is {status}; portraits need a finished extraction"`.

### 7.1 `Portrait` object

| Field          | Type             | Notes                                                                   |
|----------------|------------------|-------------------------------------------------------------------------|
| `id`           | number           |                                                                         |
| `characterId`  | number           |                                                                         |
| `kind`         | `PortraitKind`   |                                                                         |
| `status`       | `PortraitStatus` |                                                                         |
| `storyOffset`  | number           | Slot. `0` for the base.                                                 |
| `version`      | number           | 1, 2, … within the slot.                                                |
| `parentId`     | number \| null   | Portrait this one was derived from.                                     |
| `description`  | string \| null   | English visual description used for drawing; filled once generation starts. |
| `userPrompt`   | string \| null   | The user's change for `EDIT` portraits.                                 |
| `invented`     | boolean          | The book never describes the looks; they were inferred from clothing/role. Worth flagging in the UI. |
| `model`        | string \| null   | Image model; set when READY.                                            |
| `costUsd`      | number           | `0` until READY.                                                        |
| `errorMessage` | string \| null   | Reason when `FAILED`.                                                   |
| `imageUrl`     | string \| null   | `/api/portraits/{id}/image`; `null` until READY.                        |
| `createdAt`    | string           |                                                                         |
| `updatedAt`    | string           |                                                                         |

### 7.2 `GET /api/characters/{characterId}/portraits` — list portraits

`200` → `Portrait[]` ordered by `storyOffset`, then `version` (all slots, all versions, any status) · `404`
`"Character {id} not found"`.

Use it to poll portraits that are being generated.

### 7.3 `POST /api/characters/{characterId}/portraits[?offset={n}]` — get or generate a portrait

Returns the portrait that shows the character at text position `offset` (the base when `offset` is omitted). No body.

| Query param | Type   | Required | Constraint |
|-------------|--------|----------|------------|
| `offset`    | number | no       | `>= 0`     |

The server maps `offset` to a slot. If the character's look has not changed since the base, the **base** portrait is
returned even though an offset was given.

| Status | Body       | When                                                                                         |
|--------|------------|----------------------------------------------------------------------------------------------|
| 200    | `Portrait` | A READY portrait for that slot exists; it is returned (no new generation).                   |
| 202    | `Portrait` | It is being generated: either one already in progress, or a new one just queued (`PENDING`). If a look needs a base that does not exist yet, the base is queued too; the returned portrait is the look. |
| 400    | Framework  | `offset` negative or not a number.                                                           |
| 404    | Problem    | Character or book not found.                                                                 |
| 409    | Problem    | Book not in `GENERATING_CHARACTERS`/`READY`; or a look is needed while the base is still being generated (`"... request the look again when it is READY"`). |

After a `FAILED` generation, calling this endpoint again queues a new version.

### 7.4 `POST /api/portraits/{portraitId}/edits` — edit a portrait

```json
{ "prompt": "give her a straw bonnet" }
```

| Field    | Type   | Required | Constraint                 |
|----------|--------|----------|----------------------------|
| `prompt` | string | yes      | not blank, ≤ 500 characters |

| Status | Body       | When                                                                                       |
|--------|------------|--------------------------------------------------------------------------------------------|
| 202    | `Portrait` | New `EDIT` portrait queued (`PENDING`), next version of the source's slot.                 |
| 400    | Framework  | Missing/blank/too long `prompt`, or no body.                                               |
| 404    | Problem    | `"Portrait {id} not found"`.                                                               |
| 409    | Problem    | Source is not READY (`"Portrait {id} is FAILED; only a READY portrait can be edited"`), or book not accepting. |

### 7.5 `GET /api/portraits/{portraitId}/image` — portrait image

Binary image (`Content-Type` is the stored type, typically `image/png` or `image/jpeg`), 3:4 portrait orientation.
`Cache-Control: max-age=31536000, public, immutable` — an image never changes, so it can be cached forever.

`200` image · `404` `"Portrait {id} has no image"` (missing or not READY).

Use directly in `<img src>`.

---

## 8. Comics

A comic turns one scene into 2–10 panels. The image of each panel **contains no text**: the frontend draws the speech
bubbles from each panel's `lines`, preferably inside its `bubbleArea`.

### 8.1 Comic lifecycle

```
PENDING ──► SCRIPTING ──► DRAWING_BACKGROUND ──► DRAWING_PANELS ──► READY
   └────────────┴──────────────────┴─────────────────────┴──────────► FAILED
```

| Status               | Meaning for the UI                                                                                   |
|----------------------|------------------------------------------------------------------------------------------------------|
| `PENDING`            | Queued.                                                                                              |
| `SCRIPTING`          | Writing the panel-by-panel script and checking its dialog. `panels` is usually still empty. |
| `DRAWING_BACKGROUND` | Script done: `panels` (with characters and dialog lines) and `locations` are available, without images. Background plates are being drawn. |
| `DRAWING_PANELS`     | Each panel now has an image version `PENDING` → `GENERATING` → `READY`/`FAILED`. The first panel of each view (location + camera side) is drawn first, then the others in parallel; images can be shown as they arrive. |
| `READY`              | Finished. **Some panels may have failed** — check each panel's images.                               |
| `FAILED`             | Failed before the panels, or every panel failed; see `errorMessage`.                                 |

A comic has up to 4 background plates (empty views of a location from one side), each with its own `status`
(`ImageStatus`) in `backgrounds`. A failed plate does not fail the comic: its panels are drawn without it.

### 8.2 `Comic` object

| Field                   | Type                   | Notes                                                                       |
|-------------------------|------------------------|-----------------------------------------------------------------------------|
| `id`                    | number                 |                                                                             |
| `bookId`                | number                 |                                                                             |
| `sceneId`               | number \| null         | `null` if the scene no longer exists.                                       |
| `userPrompt`            | string \| null         | Prompt the comic was requested with.                                        |
| `requestedPanelCount`   | number \| null         | `null` = the script chose.                                                  |
| `selectionReason`       | string \| null         | Why the scene was picked for the prompt.                                    |
| `status`                | `ComicStatus`          |                                                                             |
| `scriptModel`           | string \| null         | Set after scripting.                                                        |
| `imageModel`            | string \| null         | Image model the comic is drawn with (`null` only on very old comics).       |
| `locations`             | `ComicLocation[]` \| null | Places the panels play in (`locationIndex`, `name`, `description`, `roomLayout`). **`null` in lists and in the create response.** |
| `backgrounds`           | `ComicBackground[]`    | One plate per view, primaries first: `id`, `locationIndex`, `facing` (`CameraFacing`), `sourceBackgroundId` (primary plate it was drawn from, `null` for a primary), `status`, `model`, `costUsd`, `errorMessage`, `imageUrl` (`/api/comic-backgrounds/{id}`, `null` until READY). Empty before drawing. |
| `backgroundUrl`         | string \| null         | `/api/comics/{id}/background`: primary plate of location 0; `null` until it is READY. |
| `inputTokens`           | number                 | Text-model usage of this comic.                                             |
| `outputTokens`          | number                 |                                                                             |
| `costUsd`               | number                 | Text-model cost.                                                            |
| `imageCostUsd`          | number                 | Image cost (grows as panels are drawn or regenerated).                     |
| `errorMessage`          | string \| null         |                                                                             |
| `panels`                | `Panel[]` \| null      | Reading order. **`null` in lists and in the create response**; filled by `GET /api/comics/{id}`. |
| `createdAt`             | string                 |                                                                             |
| `updatedAt`             | string                 |                                                                             |

**`Panel`**

| Field          | Type               | Notes                                                                          |
|----------------|--------------------|--------------------------------------------------------------------------------|
| `id`           | number             | Use for regeneration.                                                          |
| `panelIndex`   | number             | 0-based reading order.                                                         |
| `shot`         | `PanelShot`        |                                                                                |
| `aspect`       | `PanelAspect`      | Aspect ratio of the panel image — use it to lay out the page before images load. |
| `composition`  | string             | What the panel shows (descriptive; refers to characters by label A/B/C).       |
| `locationIndex` | number            | Index into the comic's `locations`.                                            |
| `cameraFacing` | `CameraFacing` \| null | `BACK` (the establishing view), `FRONT` (reverse shot), `LEFT`, `RIGHT`.   |
| `backgroundId` | number \| null     | The plate the panel is drawn with; `null` when no plate shows its view.        |
| `extras`       | string \| null     | Background figures, if any.                                                    |
| `sourceQuote`  | string \| null     | Book passage the panel adapts.                                                 |
| `sourceStart`  | number \| null     | Offsets of `sourceQuote`.                                                      |
| `sourceEnd`    | number \| null     |                                                                                |
| `narration`    | string \| null     | Narrator's passage spoken before the panel's lines in narration (§8.11). **Never letter it.** `null` when none. |
| `characters`   | `PanelCharacter[]` | Visible characters, ordered by `label`.                                        |
| `lines`        | `PanelLine[]`      | Dialog lines in speaking order (may be empty).                                 |
| `images`       | `PanelImage[]`     | Every version, oldest first. **Show the highest-`version` READY one.**         |

**`PanelCharacter`**: `label` (`"A"`, `"B"` or `"C"`), `name`, `characterId` (`null` when the name matches no book
character), `portraitId` (reference portrait used for drawing, may be `null`), `pose`.

**`PanelLine`**

| Field                | Type           | Notes                                                       |
|----------------------|----------------|-------------------------------------------------------------|
| `lineIndex`          | number         | Speaking order within the panel.                            |
| `speakerCharacterId` | number \| null | `null` when the speaker is not a known character.           |
| `speakerName`        | string \| null |                                                             |
| `text`               | string         | Spoken words only (no "he said"). Put this in the bubble.   |
| `startOffset`        | number \| null | Where the line is in the book text.                         |
| `endOffset`          | number \| null |                                                             |
| `delivery`           | string \| null | English directions for how the line is said, e.g. `"whispers, frightened"`; `null` when neutral. Used by narration. |

To point a bubble at its speaker, match `speakerCharacterId` with a `PanelCharacter.characterId` in the same panel
(the speaker may also be off-panel).

**`PanelImage`**

| Field          | Type                | Notes                                                                        |
|----------------|---------------------|------------------------------------------------------------------------------|
| `id`           | number              |                                                                              |
| `panelId`      | number              |                                                                              |
| `version`      | number              | 1, 2, …                                                                      |
| `status`       | `ImageStatus`       |                                                                              |
| `userPrompt`   | string \| null      | Instruction given when regenerating.                                         |
| `model`        | string \| null      | Image model; set when READY.                                                 |
| `costUsd`      | number              |                                                                              |
| `errorMessage` | string \| null      |                                                                              |
| `reviewScore`  | number \| null      | Automatic quality score 0–100; `null` when not reviewed.                    |
| `attempts`     | number              | Drawings made for this version; only the best one is kept.                   |
| `imageUrl`     | string \| null      | `/api/panel-images/{id}`; `null` until READY.                                |
| `bubbleArea`   | `BubbleArea` \| null| Where speech bubbles fit; `null` when not READY or no quiet area was found.  |
| `bubbles`      | `Bubble[]` \| null  | The reader's saved bubbles, by `lineIndex`; `null` when never edited (lay them out from `bubbleArea`) or the image has no `bubbleArea`. See §8.10. |
| `captions`     | `Caption[]` \| null | The reader's saved caption lines, by `lineIndex`; `null` when never edited (show `lines`) or the image has a `bubbleArea`. See §8.10. |
| `createdAt`    | string              |                                                                              |
| `updatedAt`    | string              |                                                                              |

**`BubbleArea`**: `x`, `y`, `width`, `height` — fractions (0–1) of the image width/height, measured from the top-left
corner. Pixel box = `x * imgWidth`, `y * imgHeight`, `width * imgWidth`, `height * imgHeight`.

```json
{
  "id": 40,
  "bookId": 12,
  "sceneId": 318,
  "userPrompt": "first meeting of Elizabeth and Darcy",
  "requestedPanelCount": 4,
  "selectionReason": "Darcy first sees Elizabeth at the Meryton assembly.",
  "status": "READY",
  "scriptModel": "claude-sonnet-5-5",
  "imageModel": "gemini-3-pro-image",
  "locations": [
    { "locationIndex": 0, "name": "assembly room",
      "description": "A candle-lit assembly room with a polished wooden floor…",
      "roomLayout": "musicians' dais: back wall; tall windows: left wall; double doors: front wall" }
  ],
  "backgrounds": [
    { "id": 90, "locationIndex": 0, "facing": "BACK", "sourceBackgroundId": null, "status": "READY",
      "model": "gemini-3-pro-image", "costUsd": 0.1402, "errorMessage": null, "imageUrl": "/api/comic-backgrounds/90" }
  ],
  "backgroundUrl": "/api/comics/40/background",
  "inputTokens": 48211,
  "outputTokens": 9120,
  "costUsd": 0.187622,
  "imageCostUsd": 0.712800,
  "errorMessage": null,
  "panels": [
    {
      "id": 501,
      "panelIndex": 0,
      "shot": "WIDE",
      "aspect": "LANDSCAPE",
      "composition": "A stands at the edge of the dance floor; B looks away…",
      "locationIndex": 0,
      "cameraFacing": "BACK",
      "backgroundId": 90,
      "extras": "dancing couples in the background",
      "sourceQuote": "She is tolerable, but not handsome enough to tempt me",
      "sourceStart": 30120,
      "sourceEnd": 30174,
      "characters": [
        { "label": "A", "name": "Fitzwilliam Darcy", "characterId": 302, "portraitId": 78, "pose": "arms folded" },
        { "label": "B", "name": "Elizabeth Bennet", "characterId": 301, "portraitId": 77, "pose": "seated" }
      ],
      "lines": [
        {
          "lineIndex": 0,
          "speakerCharacterId": 302,
          "speakerName": "Fitzwilliam Darcy",
          "text": "She is tolerable, but not handsome enough to tempt me.",
          "startOffset": 30120,
          "endOffset": 30174
        }
      ],
      "images": [
        {
          "id": 901,
          "panelId": 501,
          "version": 1,
          "status": "READY",
          "userPrompt": null,
          "model": "gemini-3-pro-image",
          "costUsd": 0.134,
          "errorMessage": null,
          "reviewScore": 86,
          "attempts": 1,
          "imageUrl": "/api/panel-images/901",
          "bubbleArea": { "x": 0.05, "y": 0.04, "width": 0.42, "height": 0.22 },
          "bubbles": null,
          "captions": null,
          "createdAt": "2026-11-29T14:02:10.000000Z",
          "updatedAt": "2026-11-29T14:02:51.000000Z"
        }
      ]
    }
  ],
  "createdAt": "2026-11-29T14:00:01.000000Z",
  "updatedAt": "2026-11-29T14:03:30.000000Z"
}
```

### 8.3 `POST /api/books/{bookId}/comics` — create a comic

```json
{ "sceneId": 318, "prompt": "only the dance refusal", "panelCount": 4 }
```

| Field        | Type   | Required          | Constraint      | Notes                                                                  |
|--------------|--------|-------------------|-----------------|------------------------------------------------------------------------|
| `sceneId`    | number | one of the two    |                 | Scene to adapt (from `GET /api/books/{id}/scenes`).                    |
| `prompt`     | string | one of the two    | ≤ 500 characters | Without `sceneId`: describes which scene to draw (e.g. `"first meeting of Elizabeth and Darcy"`); the server picks it. With `sceneId`: guides the script (e.g. adapt only part of the scene). |
| `panelCount` | number | no                | 2–10            | `null`/omitted lets the script choose.                                  |

At least one of `sceneId` or a non-blank `prompt` is required.

A scene may have any number of comics: every request writes a new script, without knowing the earlier ones, and draws
it anew.

When only a `prompt` is given, the scene is picked by an AI call **during the request**, so the response can take a
few seconds.

**Response `202`** → `ComicCreated`:

| Field          | Type                     | Notes                                                                    |
|----------------|--------------------------|--------------------------------------------------------------------------|
| `comic`        | `Comic`                  | `status: "PENDING"`, `panels: null`. Poll `GET /api/comics/{comic.id}`.   |
| `scene`        | `SceneChoice` \| null    | The scene picked for the prompt; `null` when `sceneId` was given.        |
| `alternatives` | `SceneChoice[]` \| null  | Up to 2 other plausible scenes; `null` when `sceneId` was given.         |

**`SceneChoice`**: `sceneId`, `sceneIndex`, `summary`, `reason` (why it matches the prompt).

UX tip: show the picked scene with its alternatives; if the pick is wrong, delete the queued comic and create a new
one with an alternative's `sceneId` (and the same prompt).

```json
{
  "comic": { "id": 40, "status": "PENDING", "panels": null, "...": "..." },
  "scene": { "sceneId": 318, "sceneIndex": 7, "summary": "The Meryton assembly…", "reason": "Darcy first sees Elizabeth." },
  "alternatives": [
    { "sceneId": 340, "sceneIndex": 15, "summary": "Netherfield ball…", "reason": "Their first dance together." }
  ]
}
```

| Status | Body      | When                                                                                               |
|--------|-----------|----------------------------------------------------------------------------------------------------|
| 202    | `ComicCreated` | Queued.                                                                                       |
| 400    | Framework | Neither `sceneId` nor `prompt`; `prompt` too long; `panelCount` outside 2–10; invalid JSON / no body. |
| 404    | Problem   | `"Book {id} not found"`, `"Scene {id} not found"`, `"Scene {id} not found in book {bookId}"`.      |
| 409    | Problem   | Book not `GENERATING_CHARACTERS`/`READY` (`"... comics need a finished extraction"`); scene has no located text (`"Scene {id} has no located text; choose another scene"`). |
| 422    | Problem   | `"No scene matches the prompt: <reason>"` or `"Book {id} has no scenes"`.                          |
| 502    | Problem   | The AI scene selection failed; retry.                                                              |

### 8.4 `GET /api/books/{bookId}/comics` — list a book's comics

`200` → `Comic[]` newest first, with `panels: null` · `404` book not found.

### 8.5 `GET /api/comics/{comicId}` — get a comic with panels

`200` → `Comic` with `panels` filled · `404` `"Comic {id} not found"`.

This is the endpoint to poll while a comic is generated or a panel is regenerated.

### 8.6 `DELETE /api/comics/{comicId}` — delete a comic

Allowed in any status (a running job just stops being visible).

`204` · `404` `"Comic {id} not found"`.

### 8.7 `POST /api/panels/{panelId}/images` — regenerate one panel

Draws a new version of the panel image. Body is optional:

```json
{ "prompt": "make it rain" }
```

| Field    | Type   | Required | Constraint        |
|----------|--------|----------|-------------------|
| `prompt` | string | no       | ≤ 500 characters  |

| Status | Body          | When                                                                                     |
|--------|---------------|------------------------------------------------------------------------------------------|
| 202    | `PanelImage`  | New version queued (`PENDING`). Poll `GET /api/comics/{comicId}` and look at the panel's `images`. |
| 400    | Framework     | `prompt` too long; invalid JSON.                                                         |
| 404    | Problem       | `"Panel {id} not found"`.                                                                |
| 409    | Problem       | Comic not finished (`"Comic {id} is DRAWING_PANELS; regenerate panels once it has finished"`), or book not accepting. |

Several regenerations of the same panel may run at once; each gets its own version. If the comic was `FAILED` because
all its panels failed, a successful regeneration turns it `READY`.

### 8.8 `GET /api/comics/{comicId}/background` and `GET /api/comic-backgrounds/{backgroundId}` — background images

Binary image, `Cache-Control: max-age=31536000, public, immutable`. The first returns the primary plate of location 0;
the second any plate by its id from `backgrounds`.

`200` · `404` `"Comic {id} not found"`, `"Comic {id} has no background image"` or `"Background {id} has no image"`
(not READY).

### 8.9 `GET /api/panel-images/{imageId}` — panel image

Binary image, `Cache-Control: max-age=31536000, public, immutable`. Its aspect ratio matches the panel's `aspect`.

`200` · `404` `"Panel image {id} has no image"` (missing or not READY).

### 8.10 Lettering — saving the reader's bubbles and captions

Lettering belongs to one **image version**: a regenerated panel or a redrawn comic starts with none. The panel's
`lines` are never changed; edited text is kept in the lettering only, so a reset brings the book's words back.
Every save sends **all** items of the image, one per dialog line of the panel, and replaces what was saved before.
Send saves for one image one at a time (move/resize/tail on pointer release, text on blur).

#### `PUT /api/panel-images/{imageId}/bubbles` — for an image with a `bubbleArea`

```json
{ "bubbles": [
  { "lineIndex": 0, "text": "She is tolerable.", "x": 0.05, "y": 0.04, "width": 0.4, "height": null,
    "tailX": 0.3, "tailY": 0.6, "seed": 1.5 }
] }
```

**`Bubble`** — geometry in fractions (0–1) of the image from its top-left corner:

| Field          | Type           | Required | Notes                                                                   |
|----------------|----------------|----------|-------------------------------------------------------------------------|
| `lineIndex`    | number         | yes      | A `lineIndex` of the panel's `lines`.                                   |
| `text`         | string         | yes      | Not blank, ≤ 2000 characters; stored trimmed.                           |
| `x`, `y`       | number         | yes      | Top-left corner of the body, 0–1.                                       |
| `width`        | number         | yes      | > 0, ≤ 1. Without `height`: maximum width the text wraps to.            |
| `height`       | number \| null | no       | > 0, ≤ 1. Minimum body height; `null` until the reader resizes it.      |
| `tailX`, `tailY` | number       | yes      | Tail tip, 0–1.                                                          |
| `seed`         | number         | yes      | Seed of the outline's hand-drawn wobble.                                |

#### `PUT /api/panel-images/{imageId}/captions` — for an image without a `bubbleArea`

```json
{ "captions": [ { "lineIndex": 0, "text": "She is tolerable." } ] }
```

**`Caption`**: `lineIndex`, `text` (not blank, ≤ 2000 characters; stored trimmed).

Both return **`200`** with the updated `PanelImage` (items sorted by `lineIndex`).

| Status | Body      | When                                                                                                  |
|--------|-----------|-------------------------------------------------------------------------------------------------------|
| 200    | `PanelImage` | Saved.                                                                                             |
| 400    | Framework | Missing list, `null` item, blank or too long `text`, geometry outside its range, missing required field. |
| 400    | Problem   | `"Panel image {id} has no bubble area; save captions instead"` (or the reverse); `"Panel image {id} needs one item per dialog line [0, 1]; got [0]"`. |
| 404    | Problem   | `"Panel image {id} not found"`.                                                                       |
| 409    | Problem   | `"Panel image {id} is GENERATING; letter it once it is READY"`.                                       |

#### `DELETE /api/panel-images/{imageId}/lettering` — reset

Drops the saved bubbles or captions, so `bubbles`/`captions` are `null` again. `204` · `404` `"Panel image {id} not
found"`.

### 8.11 Narration — the comic read aloud

A READY comic can be voiced on request. Its **segments**, in playback order, are per panel: the panel's `narration`
(spoken by the narrator), then its dialog lines. A line says what its bubble or caption on the panel's current image
says, so lettering edits change it; a line emptied by the reader is not spoken. Each segment has at most one audio clip.
Every character keeps one voice in all comics of the book.

#### `GET /api/comics/{comicId}/narration` — state, never generates

```json
{ "comicId": 18, "status": "OUTDATED", "costUsd": 0.0236, "segments": [
  { "clipId": 1, "panelId": 110, "panelIndex": 0, "lineIndex": null, "kind": "NARRATION", "speakerName": "Narrator",
    "status": "READY", "audioUrl": "/api/audio-clips/1?v=abd167d0", "durationMs": 2200 },
  { "clipId": 2, "panelId": 112, "panelIndex": 2, "lineIndex": 0, "kind": "DIALOG", "speakerName": "Ebenezer Scrooge",
    "status": "STALE", "audioUrl": "/api/audio-clips/2?v=f11642ff", "durationMs": 2400 }
] }
```

| `status` (comic) | Meaning                                                                                 |
|------------------|-----------------------------------------------------------------------------------------|
| `NONE`           | Never voiced: every segment is `MISSING`.                                               |
| `CASTING`        | Voices are being chosen for speaking characters without one (§8.12); clips are queued afterwards. Poll this endpoint. |
| `GENERATING`     | Some clips are `PENDING` or `GENERATING`. Poll this endpoint (the frontend polls every 1.5 s). |
| `READY`          | Every segment has a current clip. Also returned for a comic with no segments at all.    |
| `OUTDATED`       | Some segments are `MISSING` or `STALE` (their text changed since); the others still play. |
| `FAILED`         | Some clips failed; voicing again retries them.                                          |

Segment `status`: `MISSING`, `PENDING`, `GENERATING`, `READY`, `STALE` (plays the old audio), `FAILED`. `audioUrl` and
`durationMs` are set only while the clip has audio of its last generation (`READY` or `STALE`). The `v` parameter
changes whenever the clip is generated again, so the audio can be cached for good.

#### `POST /api/comics/{comicId}/narration` — give them voice

Queues a clip for every segment that is `MISSING`, `STALE` or `FAILED`, removes clips of segments that no longer exist,
and returns **`202`** with the new state (usually `GENERATING`). Segments already `READY` are not generated again. When
speaking characters have no voice yet, Claude first chooses one for each from the voice library (§8.12): the response
is then `CASTING`, and the clips are queued once casting ends (characters it cannot cast get a default voice).

#### `GET /api/audio-clips/{clipId}` — clip audio

`200` `audio/mpeg` bytes, cached for a year · `404` `"Audio clip {id} not found"` (unknown or no audio yet).

| Status | Body    | When                                                                                       |
|--------|---------|--------------------------------------------------------------------------------------------|
| 404    | Problem | `"Comic {id} not found"`.                                                                  |
| 409    | Problem | `"Comic {id} is DRAWING_PANELS; give it a voice once it is READY"`; on `POST` also `"Voice narration is not configured; set ELEVENLABS_API_KEY"`. |

### 8.12 Character voices

Every character keeps one voice in all comics of the book. Claude (Haiku by default) chooses it from the ElevenLabs voice library
by the voices' descriptions, from what the book says about the character and, when given, the user's wish; it never
hears them. Voices of the book's other characters and the narrator's are never chosen. Any voice speaks any language,
so a voice's own language does not rule it out. A character Claude cannot cast gets a voice from the default pools
(`reason` is then `null`).

**`CharacterVoice`**

| Field         | Type           | Notes                                                                                 |
|---------------|----------------|---------------------------------------------------------------------------------------|
| `voiceId`     | string         | ElevenLabs voice id.                                                                   |
| `name`        | string \| null | Voice name.                                                                           |
| `description` | string \| null | What it sounds like, from the voice library.                                           |
| `reason`      | string \| null | Why Claude chose it (English); `null` for a default voice.                             |
| `prompt`      | string \| null | The user's wish it was chosen for; `null` when chosen from the book alone.             |
| `sampleUrl`   | string         | `/api/characters/{id}/voice/sample?v={voiceId}`: the character introducing themselves. |

#### `POST /api/characters/{characterId}/voice` — choose a voice

Body (optional): `{ "prompt": "older, raspy, Scottish accent" }` (≤ 500 chars; blank or absent = from the book alone).
Chooses a voice, a **different** one when the character has a voice, and answers **`200`** with the `CharacterVoice`
once it is chosen, which takes up to a minute. The character's comic clips go `STALE`.

#### `DELETE /api/characters/{characterId}/voice` — remove the voice

`204`. The character's comic clips go `STALE`; the next voicing of a comic casts the character again. The voice stays
in the ElevenLabs account.

#### `GET /api/characters/{characterId}/voice/sample` — hear the voice

`200` `audio/mpeg`: "Hi! My name is …" in the book's language, synthesized on first request (a few seconds) and kept;
cached for a year (the URL changes with the voice).

| Status | Body    | When                                                                                         |
|--------|---------|----------------------------------------------------------------------------------------------|
| 400    | Problem | `prompt` longer than 500 characters.                                                          |
| 404    | Problem | `"Character {id} not found"`; on `sample` also `"Character {id} has no voice"`.               |
| 409    | Problem | `"Choosing voices is not configured; set ELEVENLABS_API_KEY and VOICE_CASTING_ENABLED"` (`POST`); `"Voice narration is not configured; set ELEVENLABS_API_KEY"` (`sample` not synthesized yet). |
| 502    | Problem | `"No library voice fits {name}; try describing the voice differently"`, or an ElevenLabs or Claude call failed. |

---

## 9. Endpoint summary

| Method   | Path                                         | Success | Response          |
|----------|----------------------------------------------|---------|-------------------|
| `POST`   | `/api/books` (multipart `file`)              | 202     | `Book`            |
| `GET`    | `/api/books`                                 | 200     | `Book[]`          |
| `GET`    | `/api/books/{bookId}`                        | 200     | `Book`            |
| `DELETE` | `/api/books/{bookId}`                        | 204     | —                 |
| `POST`   | `/api/books/{bookId}/archive`                | 200     | `Book`            |
| `DELETE` | `/api/books/{bookId}/archive`                | 200     | `Book`            |
| `GET`    | `/api/books/{bookId}/characters`             | 200     | `Character[]`     |
| `GET`    | `/api/books/{bookId}/scenes?dialogOnly=`     | 200     | `Scene[]`         |
| `GET`    | `/api/books/{bookId}/locations`              | 200     | `Location[]`      |
| `GET`    | `/api/books/{bookId}/setting`                | 200     | `Setting`         |
| `GET`    | `/api/characters/{characterId}/state?offset=`| 200     | `CharacterState`  |
| `GET`    | `/api/characters/{characterId}/portraits`    | 200     | `Portrait[]`      |
| `POST`   | `/api/characters/{characterId}/portraits?offset=` | 200 / 202 | `Portrait`  |
| `POST`   | `/api/portraits/{portraitId}/edits`          | 202     | `Portrait`        |
| `GET`    | `/api/portraits/{portraitId}/image`          | 200     | image bytes       |
| `POST`   | `/api/books/{bookId}/comics`                 | 202     | `ComicCreated`    |
| `GET`    | `/api/books/{bookId}/comics`                 | 200     | `Comic[]`         |
| `GET`    | `/api/comics/{comicId}`                      | 200     | `Comic`           |
| `DELETE` | `/api/comics/{comicId}`                      | 204     | —                 |
| `POST`   | `/api/panels/{panelId}/images`               | 202     | `PanelImage`      |
| `GET`    | `/api/comics/{comicId}/background`           | 200     | image bytes       |
| `GET`    | `/api/comic-backgrounds/{backgroundId}`      | 200     | image bytes       |
| `GET`    | `/api/panel-images/{imageId}`                | 200     | image bytes       |
| `PUT`    | `/api/panel-images/{imageId}/bubbles`        | 200     | `PanelImage`      |
| `PUT`    | `/api/panel-images/{imageId}/captions`       | 200     | `PanelImage`      |
| `DELETE` | `/api/panel-images/{imageId}/lettering`      | 204     | —                 |
| `GET`    | `/api/comics/{comicId}/narration`            | 200     | `Narration`       |
| `POST`   | `/api/comics/{comicId}/narration`            | 202     | `Narration`       |
| `GET`    | `/api/audio-clips/{clipId}`                  | 200     | audio bytes       |
| `POST`   | `/api/characters/{characterId}/voice`        | 200     | `CharacterVoice`  |
| `DELETE` | `/api/characters/{characterId}/voice`        | 204     | —                 |
| `GET`    | `/api/characters/{characterId}/voice/sample` | 200     | audio bytes       |

---

## 10. TypeScript types

```ts
export type BookFormat = 'EPUB' | 'FB2' | 'TXT';
export type BookStatus = 'UPLOADED' | 'EXTRACTING_CHARACTERS' | 'EXTRACTING_SCENES'
  | 'GENERATING_CHARACTERS' | 'READY' | 'FAILED';
export type CharacterSex = 'MALE' | 'FEMALE' | 'UNDEFINED';
export type ObservationKind = 'APPEARANCE' | 'CLOTHING' | 'ROLE';
export type ObservationCategory = 'HAIR' | 'EYES' | 'FACE' | 'SKIN' | 'BUILD' | 'HEIGHT' | 'AGE' | 'MARKS' | 'OTHER'
  | 'OUTFIT' | 'TOP' | 'BOTTOM' | 'OUTERWEAR' | 'FOOTWEAR' | 'HEADWEAR' | 'ACCESSORY'
  | 'OCCUPATION' | 'SOCIAL_CLASS';
export type TimeOfDay = 'DAWN' | 'DAY' | 'EVENING' | 'NIGHT' | 'UNKNOWN';
export type Realism = 'REALISTIC' | 'FANTASY' | 'SCIENCE_FICTION' | 'SUPERNATURAL' | 'MIXED';
export type EvidenceSource = 'CITED' | 'INFERRED';
export type SettingClueCategory = 'PERIOD' | 'REGION' | 'TECHNOLOGY' | 'MAGIC' | 'CUSTOM' | 'CLOTHING' | 'ARCHITECTURE';
export type PortraitKind = 'BASE' | 'LOOK' | 'EDIT';
export type PortraitStatus = 'PENDING' | 'GENERATING' | 'READY' | 'FAILED';
export type ComicStatus = 'PENDING' | 'SCRIPTING' | 'DRAWING_BACKGROUND' | 'DRAWING_PANELS' | 'READY' | 'FAILED';
export type ImageStatus = 'PENDING' | 'GENERATING' | 'READY' | 'FAILED';
export type PanelShot = 'ESTABLISHING' | 'WIDE' | 'MEDIUM' | 'CLOSE_UP' | 'OVER_THE_SHOULDER';
export type PanelAspect = 'SQUARE' | 'PORTRAIT' | 'LANDSCAPE' | 'WIDE';

export interface Book {
  id: number;
  title: string;
  author: string | null;
  originalFilename: string;
  format: BookFormat;
  language: string | null;
  status: BookStatus;
  charCount: number;
  chapterCount: number;
  chunksTotal: number | null;
  chunksDone: number;
  inputTokens: number;
  outputTokens: number;
  costUsd: number;
  imageCostUsd: number;
  errorMessage: string | null;
  archivedAt: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface Observation {
  id: number;
  kind: ObservationKind;
  category: ObservationCategory;
  description: string;
  quote: string;
  startOffset: number | null;
  endOffset: number | null;
  chapterId: number | null;
  explicitChange: boolean;
  inferred: boolean;
  temporary: boolean;
}

export interface Character {
  id: number;
  canonicalName: string;
  sex: CharacterSex;
  firstOffset: number | null;
  aliases: string[];
  portraitId: number | null;
  observations: Observation[];
  voice: CharacterVoice | null;
}

export interface CharacterVoice {
  voiceId: string;
  name: string | null;
  description: string | null;
  reason: string | null;
  prompt: string | null;
  sampleUrl: string;
}

export interface CharacterState {
  characterId: number;
  canonicalName: string;
  sex: CharacterSex;
  offset: number;
  appearance: Observation[];
  clothing: Observation[];
  role: Observation[];
}

export interface Scene {
  id: number;
  sceneIndex: number;
  chapterId: number | null;
  startOffset: number | null;
  endOffset: number | null;
  summary: string;
  hasDialog: boolean;
  location: { id: number; name: string } | null;
  locationQuote: string | null;
  timeOfDay: TimeOfDay;
  timeMarker: string | null;
  timelineShift: boolean;
  timelineNote: string | null;
  characters: { characterId: number; name: string; speaks: boolean }[];
}

export interface Location {
  id: number;
  name: string;
  visualDescription: string | null;
  firstOffset: number | null;
}

export interface SettingClue {
  id: number;
  category: SettingClueCategory;
  description: string;
  quote: string;
  startOffset: number | null;
  endOffset: number | null;
  chapterId: number | null;
}

export interface Setting {
  bookId: number;
  realism: Realism;
  genre: string | null;
  period: string | null;
  periodSource: EvidenceSource;
  region: string | null;
  technology: string | null;
  clothingNorms: string | null;
  architecture: string | null;
  visualMood: string | null;
  promptLine: string;
  clues: SettingClue[];
}

export interface Portrait {
  id: number;
  characterId: number;
  kind: PortraitKind;
  status: PortraitStatus;
  storyOffset: number;
  version: number;
  parentId: number | null;
  description: string | null;
  userPrompt: string | null;
  invented: boolean;
  model: string | null;
  costUsd: number;
  errorMessage: string | null;
  imageUrl: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface BubbleArea { x: number; y: number; width: number; height: number }

export interface Bubble {
  lineIndex: number; text: string; x: number; y: number; width: number; height: number | null;
  tailX: number; tailY: number; seed: number;
}
export interface Caption { lineIndex: number; text: string }

export interface PanelImage {
  id: number;
  panelId: number;
  version: number;
  status: ImageStatus;
  userPrompt: string | null;
  model: string | null;
  costUsd: number;
  errorMessage: string | null;
  reviewScore: number | null;
  attempts: number;
  imageUrl: string | null;
  bubbleArea: BubbleArea | null;
  bubbles: Bubble[] | null;
  captions: Caption[] | null;
  createdAt: string;
  updatedAt: string;
}

export interface PanelCharacter {
  label: 'A' | 'B' | 'C';
  name: string;
  characterId: number | null;
  portraitId: number | null;
  pose: string | null;
}

export interface PanelLine {
  lineIndex: number;
  speakerCharacterId: number | null;
  speakerName: string | null;
  text: string;
  startOffset: number | null;
  endOffset: number | null;
  delivery: string | null;
}

export type CameraFacing = 'BACK' | 'FRONT' | 'LEFT' | 'RIGHT';

export interface ComicLocation {
  locationIndex: number;
  name: string | null;
  description: string;
  roomLayout: string | null;
}

export interface ComicBackground {
  id: number;
  locationIndex: number;
  facing: CameraFacing;
  sourceBackgroundId: number | null;
  status: ImageStatus;
  model: string | null;
  costUsd: number;
  errorMessage: string | null;
  imageUrl: string | null;
}

export interface Panel {
  id: number;
  panelIndex: number;
  shot: PanelShot;
  aspect: PanelAspect;
  composition: string;
  locationIndex: number;
  cameraFacing: CameraFacing | null;
  backgroundId: number | null;
  extras: string | null;
  sourceQuote: string | null;
  sourceStart: number | null;
  sourceEnd: number | null;
  narration: string | null;
  characters: PanelCharacter[];
  lines: PanelLine[];
  images: PanelImage[];
}

export interface Comic {
  id: number;
  bookId: number;
  sceneId: number | null;
  userPrompt: string | null;
  requestedPanelCount: number | null;
  selectionReason: string | null;
  status: ComicStatus;
  scriptModel: string | null;
  imageModel: string | null;
  locations: ComicLocation[] | null;
  backgrounds: ComicBackground[];
  backgroundUrl: string | null;
  inputTokens: number;
  outputTokens: number;
  costUsd: number;
  imageCostUsd: number;
  errorMessage: string | null;
  panels: Panel[] | null;
  createdAt: string;
  updatedAt: string;
}

export type NarrationStatus = 'NONE' | 'CASTING' | 'GENERATING' | 'READY' | 'OUTDATED' | 'FAILED';
export type SegmentStatus = 'MISSING' | 'PENDING' | 'GENERATING' | 'READY' | 'STALE' | 'FAILED';

export interface NarrationSegment {
  clipId: number | null;
  panelId: number;
  panelIndex: number;
  lineIndex: number | null;
  kind: 'NARRATION' | 'DIALOG';
  speakerName: string | null;
  status: SegmentStatus;
  audioUrl: string | null;
  durationMs: number | null;
}

export interface Narration {
  comicId: number;
  status: NarrationStatus;
  costUsd: number;
  segments: NarrationSegment[];
}

export interface SceneChoice { sceneId: number; sceneIndex: number; summary: string; reason: string | null }

export interface ComicCreated {
  comic: Comic;
  scene: SceneChoice | null;
  alternatives: SceneChoice[] | null;
}

export interface ComicRequest { sceneId?: number; prompt?: string; panelCount?: number }
export interface PanelImageRequest { prompt?: string }
export interface BubblesRequest { bubbles: Bubble[] }
export interface CaptionsRequest { captions: Caption[] }
export interface PortraitEditRequest { prompt: string }

/** Application error (application/problem+json). */
export interface Problem { type: string; title: string; status: number; detail: string; instance: string }
/** Framework error (validation, malformed request). */
export interface FrameworkError { timestamp: string; status: number; error: string; path: string }

/** Image to show for a panel: the highest-version READY image. */
export const currentPanelImage = (panel: Panel): PanelImage | undefined =>
  panel.images.filter(i => i.status === 'READY').sort((a, b) => b.version - a.version)[0];
```
