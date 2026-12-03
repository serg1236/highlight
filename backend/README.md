# `highlight-backend`

Spring Boot **4.2.0** / **Java 21** REST API that ingests novels (EPUB, FB2, TXT) and uses a cheap Claude model (Claude
Haiku 5.5 by default) to build the material an illustration pipeline needs: a cited character catalogue, a scene index,
a location catalogue and the book's world setting. For each named character who speaks, acts or is described, it stores
name aliases, sex (`MALE`, `FEMALE` or `UNDEFINED` when the text doesn't make it clear), plus appearance, clothing and
role (occupation, social class) observations. Appearance and clothing are the priority, with each garment and accessory
as its own observation. Every garment put on or taken off is its own observation flagged `explicitChange`, filed under
the category of what it replaces (a dressing-gown is `OUTERWEAR`); a garment taken off and not replaced is recorded as
the bare state ("no cravat"). For ghosts, creatures and other non-human beings every stated feature is kept: proportions,
light they give off, bare body parts, objects they carry. Role is limited to one occupation and one social class per
character per chunk. Appearance and
clothing must be stated by the text; role and age may be implied by it and are then flagged `inferred`. A passing state
(an injury, bruise, blood, dirt, or wet, stained or torn clothes; not scars or tattoos) is flagged `temporary` and lasts
only until the end of the scene it is stated in. Books extracted before this flag existed have none. Each observation
carries the verbatim source quote and its character offset in the book text, so later steps can ask "what does this
character look like at offset N". Offsets always come from searching the book text for the quote, never from the model.
When an observation's quote was slightly altered by the model (a word ending changed, a small word dropped, parts joined
with "..."), it is matched approximately to the passage it came from. An observation whose quote still can't be found is
kept without offsets and is ignored by state-at-offset queries. Scenes,
locations and the setting (realism, period, region, technology, clothing norms, architecture, mood and a short
`promptLine` for image prompts) follow the same rule: offsets come from located quotes, and the period is marked `CITED`
or `INFERRED`.

After extraction, a Google Gemini image model (Nano Banana 2 by default) draws **reference portraits** of the most
significant characters, so later comic panels can keep them looking the same. Each character has one base portrait, plus
looks for later points in the story where the book describes a change, plus versions edited from a user's prompt.
Prompts are built only from English descriptions and the setting, never from names, titles or book text, and every
image uses the art style stored in the `image_style` table.

**Comics** turn one scene into 2–10 panels. A comic is requested by scene id, or by a prompt such as "first meeting of
Elizabeth and Darcy", which Haiku maps to a scene. Claude Sonnet 5.5 then writes the panel script, keeping only the
spoken words of dialog lines, without narration such as "he said". Gemini draws up to four empty background plates (no people), one
per view the panels need (a place seen from one side, such as the room, its reverse side or the corridor someone steps
into), and then every panel, using its own view's plate and the portraits of the visible characters at the scene's
offset as reference images. Panels contain no text: each panel stores its dialog lines and speakers, so the frontend
draws the speech bubbles. The reader's edits to the bubbles (text, position, size, tail) or to the caption lines are
saved per image version.

**Narration** reads a READY comic aloud on request. The script also gives each panel a short narrator's passage from
the book (spoken only, never lettered) and each line a delivery such as "whispers, frightened". On request, ElevenLabs
turns every segment (a panel's narration, a dialog line) into its own clip, in the voice of the speaking character, so
the frontend can light up each bubble while its clip plays. Each character's voice is chosen by Claude (Haiku by default) from
the ElevenLabs voice library by the voices' descriptions, from what the book says about the character or a user's wish,
and can be heard, removed and chosen again on the character page. Narration is off until `ELEVENLABS_API_KEY` is set.

For AI/agent conventions (rules, skills), see [`CLAUDE.md`](../CLAUDE.md).

## Behavior

- **Entry:** [`BookController`](src/main/java/com/highlight/controller/BookController.java) and [
  `CharacterController`](src/main/java/com/highlight/controller/CharacterController.java):
    - `POST /api/books` (multipart field `file`) parses and stores the book, then returns **202** with status
      `UPLOADED`.
    - `GET /api/books`, `GET /api/books/{id}` show status, progress (`chunksDone/chunksTotal`), tokens and `costUsd`.
    - `DELETE /api/books/{id}` deletes the book and everything extracted from it.
    - `POST /api/books/{id}/archive` archives a `READY` or `FAILED` book, `DELETE /api/books/{id}/archive` returns it to
      the shelf. An archived book is read-only: every change to its comics, lettering, portraits, voices and narration
      answers **409**. Jobs already running finish, and the book can still be deleted.
    - `GET /api/books/{id}/characters` lists characters with aliases and observations.
    - `GET /api/characters/{id}/state?offset=N` returns the latest appearance, clothing and role observation per
      category at or before offset `N`, skipping `temporary` observations whose scene ended before `N`.
    - `GET /api/books/{id}/scenes?dialogOnly=false` lists scenes in reading order with offsets, summary, location, time
      of day, timeline shift and the characters present (and whether they speak).
    - `GET /api/books/{id}/locations` lists locations with one merged visual description each.
    - `GET /api/books/{id}/setting` returns the world setting with the cited clues it was built from; **404** until
      extraction has produced it.
- **Portraits:** [`PortraitController`](src/main/java/com/highlight/controller/PortraitController.java):
    - `GET /api/characters/{id}/portraits` lists every version of every portrait of the character. `GET /api/books/{id}/characters`
      also returns each character's `portraitId` (the newest READY base portrait).
    - `POST /api/characters/{id}/portraits[?offset=N]` returns the portrait that shows the character at offset `N`, or
      the base portrait when `offset` is omitted. It returns **200** when the portrait exists, or **202** with a queued
      portrait otherwise. A missing base portrait is generated before the look.
    - `POST /api/portraits/{id}/edits` with body `{"prompt": "..."}` (at most 500 characters) queues the next version,
      edited from that portrait, and returns **202**.
    - `GET /api/portraits/{id}/image` returns the image bytes (`Cache-Control: immutable`); **404** until the portrait
      is READY.
- **Comics:** [`ComicController`](src/main/java/com/highlight/controller/ComicController.java):
    - `POST /api/books/{id}/comics` with body `{"sceneId": N, "prompt": "...", "panelCount": N}` queues a comic and
      returns **202**. At least one of `sceneId` and `prompt` is required. `prompt` is at most 500 characters and
      `panelCount` is 2–10; when `panelCount` is omitted, the script chooses. When there is no `sceneId`, the response
      also holds the chosen `scene` and up to 2 `alternatives` (scene id, summary, reason); retry with an alternative's
      `sceneId` when the pick is wrong. When both are given, the prompt guides the script, for example to adapt only
      part of the scene.
    - `GET /api/books/{id}/comics` lists the book's comics, newest first, without panels.
    - `GET /api/comics/{id}` returns the comic with its `locations` (index, name, description, `roomLayout`), its
      `backgrounds` (one per view: `locationIndex`, `facing`, `sourceBackgroundId`, status, `imageUrl`) and its panels
      in reading order: shot, aspect, composition, `locationIndex`, `cameraFacing` (`BACK`, `FRONT`, `LEFT`,
      `RIGHT`), `backgroundId`, visible
      characters (label A/B/C, name, `characterId`, `portraitId`, pose), dialog lines (speaker, spoken text, book
      offsets), source quote and every image version. Show the highest READY version of each panel. A READY image has
      a `bubbleArea` (`x`, `y`, `width`, `height` as 0–1 fractions from the top-left) marking its largest low-detail
      area for speech bubbles, or null when it has none, plus `reviewScore` (0–100, null when not reviewed) and
      `attempts` (drawings made for it; only the best is kept). A READY image also carries the reader's saved
      `bubbles` (with a `bubbleArea`) or `captions` (without one); both are null until the reader edits them.
    - `DELETE /api/comics/{id}` deletes the comic, and its image files after the delete commits.
    - `POST /api/comics/{id}/redraw` with an optional body `{"imageModel": "..."}` queues a **new** comic that copies
      the comic's script (locations, panels, characters, dialog, looks) and draws it again without a Claude call,
      and returns **202** with it (`sourceComicId` set). `imageModel` must be one of `highlight.comic.image.models`
      (**400** otherwise; default `highlight.comic.image.model`). Use it to compare image models or prompt changes on
      the same script. **409** while the comic is not `READY` or `FAILED`, or when it has no panels or lost its scene.
    - `POST /api/panels/{id}/images` with an optional body `{"prompt": "..."}` (at most 500 characters) queues the next
      image version of the panel and returns **202**.
    - `GET /api/comic-backgrounds/{id}`, `GET /api/comics/{id}/background` (the primary plate of the first location)
      and `GET /api/panel-images/{id}` return image bytes (`Cache-Control: immutable`); **404** until READY.
    - `PUT /api/panel-images/{id}/bubbles` with `{"bubbles": [{"lineIndex", "text", "x", "y", "width", "height",
      "tailX", "tailY", "seed"}]}` (geometry as 0–1 fractions, `height` null until resized) and
      `PUT /api/panel-images/{id}/captions` with `{"captions": [{"lineIndex", "text"}]}` replace the reader's lettering
      of a READY image and return it (**200**). Every save sends one item per dialog line of the panel; bubbles need a
      `bubbleArea`, captions need none (**400** otherwise, **409** while the image is not READY). The lettering is
      stored as JSON in `comic_panel_image.lettering`; the panel's dialog lines keep the book's words.
      `DELETE /api/panel-images/{id}/lettering` resets it (**204**). A regenerated panel or redrawn comic starts
      without lettering.
- **Startup:**
    - [`AnthropicProperties`](src/main/java/com/highlight/config/AnthropicProperties.java) and [
      `ExtractionProperties`](src/main/java/com/highlight/config/ExtractionProperties.java) are validated at bind time,
      as are [`ImageProperties`](src/main/java/com/highlight/config/ImageProperties.java), [
      `PortraitProperties`](src/main/java/com/highlight/config/PortraitProperties.java), [
      `StorageProperties`](src/main/java/com/highlight/config/StorageProperties.java) and [
      `ComicProperties`](src/main/java/com/highlight/config/ComicProperties.java). The app does not start without
      `ANTHROPIC_API_KEY` and `GEMINI_API_KEY`.
    - [`FileSystemImageStorage`](src/main/java/com/highlight/service/support/FileSystemImageStorage.java) creates the
      storage root and fails startup if it is not writable.
    - Flyway applies [`db/migration`](src/main/resources/db/migration).
    - [`InterruptedExtractionRecovery`](src/main/java/com/highlight/service/support/InterruptedExtractionRecovery.java)
      marks books left in `UPLOADED`, `EXTRACTING_CHARACTERS` or `EXTRACTING_SCENES` as `FAILED`, because jobs run in
      memory and a restart interrupts them. Portraits left `PENDING` or `GENERATING` become `FAILED`. Books left in
      `GENERATING_CHARACTERS` become `READY`, because their extracted data is complete. Comics still in progress and
      panel images left `PENDING` or `GENERATING` become `FAILED`.
- **Per upload:** the parser is chosen by file extension:
    - [`EpubBookParser`](src/main/java/com/highlight/parser/EpubBookParser.java): spine documents become chapters.
    - [`Fb2BookParser`](src/main/java/com/highlight/parser/Fb2BookParser.java): the innermost sections of the main body
      become chapters.
    - [`TxtBookParser`](src/main/java/com/highlight/parser/TxtBookParser.java): UTF-8 only; "Chapter N" / "Розділ N" /
      roman-numeral headings start chapters; Project Gutenberg framing is stripped.

  Text is normalized to paragraphs separated by a blank line. After the upload transaction commits, [
  `ExtractionJobLauncher`](src/main/java/com/highlight/service/support/ExtractionJobLauncher.java) starts the job on a
  dedicated executor.
- **Extraction job** ([
  `BookExtractionServiceImpl`](src/main/java/com/highlight/service/impl/BookExtractionServiceImpl.java)):
    1. [`BookChunker`](src/main/java/com/highlight/service/support/BookChunker.java) packs whole chapters into chunks
       twice: large chunks of at most `chunk-max-tokens` for the character pass, and small chunks of at most
       `scene-chunk-max-tokens` for the scene pass. Tokens are estimated as 4 chars per token, or 2.5 for Cyrillic text
       such as Ukrainian. Oversized chapters are split at paragraph breaks.
    2. Calls use structured output, in two passes. The book's `status` names the pass in progress:
        - **Character pass** (`EXTRACTING_CHARACTERS`), one call at a time: one **character call** ([
          `ClaudeCharacterExtractionClient`](src/main/java/com/highlight/ai/ClaudeCharacterExtractionClient.java)) per
          large chunk. It receives the roster of characters found so far and also reports the excerpt's ISO 639-1
          language.
        - **Scene pass** (`EXTRACTING_SCENES`), in parallel: one **scene call** ([
          `ClaudeSceneExtractionClient`](src/main/java/com/highlight/ai/ClaudeSceneExtractionClient.java)) per small
          chunk. Calls run in waves of up to `scene-parallelism` chunks on a per-book thread pool (`scene-<bookId>-N`).
          Each call receives the complete character roster from the first pass, the location names used by earlier
          waves and the last 3,000 characters of book text before its chunk, which tell it whether the chunk opens
          inside a scene. Results are applied in chunk order, so `chunksDone` advances in steps of up to one wave. If a call
          fails, the rest of its wave is cancelled and the book is marked `FAILED`. The character merge and world
          synthesis below also run while the status is `EXTRACTING_SCENES`. It returns scenes (start/end quotes,
          summary, characters present, location, time, timeline shift) and up to 8 setting clues. Chunks are kept small
          because the model reports far fewer scenes than there are in a long excerpt. Each scene later drives a
          background, so the prompt asks for a new scene at every change of place, time or people. A chapter break alone
          does not end a scene: a scene may go on into the next chapter and then keeps the chapter it starts in.
          Non-narrative text (title page, copyright notice, epigraph, preface) is reported as an entry of its own, so
          that the entries cover the whole excerpt, and is not stored.
        - **Coverage check**: [`SceneExtractor`](src/main/java/com/highlight/service/support/SceneExtractor.java)
          locates the reported entries and looks for text none of them covers ([
          `SceneCoverage`](src/main/java/com/highlight/service/support/SceneCoverage.java)). Each gap of at
          least 2,000 characters is logged as `Text not covered by scenes, asking again` and sent once more on its own;
          its scenes are merged in reading order. A non-narrative entry longer than 5,000 characters is not believed. A
          gap that stays open, or whose call returns no usable result, is logged as a warning and does not fail the
          book; `Extraction finished` logs the `sceneCoverage` percentage. Gap calls add to tokens and cost, not to
          `chunksDone`.

       Descriptions and location names are always in English, while quotes stay in the book's language.
    3. [`QuoteLocator`](src/main/java/com/highlight/service/support/QuoteLocator.java) resolves each quote to offsets:
       an exact match first, then one tolerant of case, whitespace, quote marks and dashes. Character observation
       quotes also fall back to an approximate match: the longest run of consecutive words shared with the text (words
       whose endings differ still match), covering at least three words and half of the quote. Each such match is
       logged as `Quote matched approximately`. Scene start and end quotes use the same fallback ([
       `SceneLocator`](src/main/java/com/highlight/service/support/SceneLocator.java)); setting quotes don't.
    4. When there is more than one chunk, one more Haiku call groups the per-chunk characters into people.
    5. [`CharacterMerger`](src/main/java/com/highlight/service/support/CharacterMerger.java) assembles the final
       characters. A character's sex is the one known value its per-chunk candidates agree on, or `UNDEFINED` if none is
       known or they conflict.
    6. One **world synthesis** call turns all setting clues and location names into the book setting, groups location
       names that mean the same place (parallel scene calls name one place differently) and writes one visual
       description per place. It refers to the names by id and never repeats them. [
       `LocationMerger`](src/main/java/com/highlight/service/support/LocationMerger.java) builds the locations and
       treats the answer defensively.
    7. [`SceneAssembler`](src/main/java/com/highlight/service/support/SceneAssembler.java) builds the scenes: offsets
       from the start and end quotes (falling back to the next scene's start or the chunk end), a first scene marked as
       continuing joins the previous chunk's last scene (also across a chapter break; not when that chunk reported no
       scenes or more than 2,000 characters lie between them), and character names are matched to canonical names or aliases.
       Names matching no character or several are skipped with a warning.
    8. The language reported by most chunks replaces the book's metadata `language` when it differs. A metadata value
       that already names that language, such as `en-US` or `English` for `en`, is kept.
    9. Extraction first deletes any earlier results of the book. There is no endpoint to re-run it, so every upload is
       a new book.
   10. The job ends in `GENERATING_CHARACTERS`, and the same thread then starts the portrait pass.
- **Portrait pass** ([`PortraitServiceImpl`](src/main/java/com/highlight/service/impl/PortraitServiceImpl.java)):
    1. Characters in at least `min-scenes` scenes that have at least one located appearance, clothing or role
       observation are ranked by speaking scenes × 2 + scenes. The top `eager-count` get a base portrait. Every other
       portrait is made on request. A character the book never describes physically (such as a first-person narrator)
       gets looks inferred from their occupation, social class and clothing, and the portrait is marked `invented`.
    2. Each portrait is one job on the `portrait-N` executor (`parallelism` threads across all books):
        - a Haiku call ([`ClaudePortraitDescriptionClient`](src/main/java/com/highlight/ai/ClaudePortraitDescriptionClient.java))
          turns the character's state and the setting into an English description of at most 80 words, with missing
          details filled in to fit the period. A blank description fails the portrait instead of reaching the image
          model;
        - a Gemini call ([`GeminiImageClient`](src/main/java/com/highlight/ai/GeminiImageClient.java)) draws the image
          from the [`PortraitPrompts`](src/main/java/com/highlight/service/support/PortraitPrompts.java) framing
          (exactly one full-body figure on a plain background), the style and the description.
    3. Each portrait belongs to a slot: a character and a story offset. The base portrait is offset `0` and shows the
       character at the end of their first scene. A category not observed by then falls back to the earliest observation of
       the book ([`CharacterStates`](src/main/java/com/highlight/service/support/CharacterStates.java)), never to a
       `temporary` one. Observations of one category stated in one passage (each within 1000 characters of the previous,
       none an `explicitChange`) are all kept, so a belt and a branch carried in the hand are both drawn; a later passage
       or an explicit change replaces them. Such a fallback is marked `(later)` in the description prompt: Haiku takes only lasting traits from it (hair, eyes, build,
       permanent scars) and ignores temporary states such as injuries or bloodstained clothes, and it never layers
       garments that replace each other. In a supernatural or fantasy setting, or for a plainly non-human being, it
       keeps every unusual feature, never dresses body parts the text calls bare, and never fills in a detail that makes
       the being ordinary.
    4. A look is stored at its change point: the offset of the latest appearance or clothing observation at the
       requested offset, or the end of the scene where a `temporary` one that was still shown expired, whichever is
       later. Once a temporary state expires, its category shows its previous observation again. A state that has not changed since the base portrait's offset is served by the base portrait.
       A look is drawn by editing the newest READY base portrait, so the face stays the same.
    5. A user edit edits the chosen portrait into the next version of the same slot. Its description is the source
       description plus the user's change, and no Haiku call is made. Consumers always use the highest READY version.
    6. Files are stored as `<root>/book<bookId>/char_<characterId>_<version>_<offset>.<ext>`. Each is written to a
       temporary file first, then moved into place, and removed again if the database update fails. Deleting a book
       removes its folder after the delete commits.
    7. When every eager portrait has finished, the book becomes `READY`. If all of them failed, `errorMessage` records
       the first error. Individual failures only mark that portrait `FAILED`.
- **Comic pass** ([`ComicServiceImpl`](src/main/java/com/highlight/service/impl/ComicServiceImpl.java)):
    1. **Scene selection** (only with a prompt and no `sceneId`) runs during the request: one Haiku call
       ([`ClaudeSceneSelectionClient`](src/main/java/com/highlight/ai/ClaudeSceneSelectionClient.java)) gets every scene
       in reading order (location, time, characters with speakers marked, summary), so ordering requests such as
       "first meeting" work. A scene without located offsets cannot be drawn (**409**).
    2. The job then runs on the `comic-N` executor (`concurrent-comics` threads) with status `SCRIPTING`: one Sonnet call
       ([`ClaudeComicScriptClient`](src/main/java/com/highlight/ai/ClaudeComicScriptClient.java)) gets the scene text,
       `context-chars` of text before and after it, the location, time of day, setting, the prompt, and the cast with
       the book's looks at the scene's start (what their portraits show). Besides the panels, it writes a continuity
       sheet: up to 3 locations (the empty place and a room layout of fixed objects and their walls, seen from its
       establishing view; a place left and returned to is one location), the location and side (`BACK`, `FRONT`,
       `LEFT`, `RIGHT`) each panel's camera faces, and each visible cast member's look in this scene (outfit by common sense, such as nightclothes in
       bed; distinctive features; props by shape) with whether it differs from the portrait and whether the scene gives
       them another body. Looks are stored per comic in `comic_character_look`, never as portrait versions. It goes
       through the beta endpoint with server-side refusal fallbacks (`fallbacks: "default"`), so a scene the model's
       safety classifiers decline can still be answered by a fallback model. A script with the wrong panel count, no
       location, a location without description or a panel naming an unknown location fails the comic.
       Still `SCRIPTING`, [`ScriptReviewLoop`](src/main/java/com/highlight/service/support/ScriptReviewLoop.java) then
       has a second Sonnet call ([
       `ClaudeScriptReviewClient`](src/main/java/com/highlight/ai/ClaudeScriptReviewClient.java)) read the comic the way
       its reader meets it ([`ScriptTranscript`](src/main/java/com/highlight/service/support/ScriptTranscript.java):
       pictures and dialog, with notes on lines that are far apart, out of order or not in the scene) next to the scene
       text. Dialog that breaks, such as a question without its answer or two distant lines that read as one
       exchange, is written again by the script model, up to `script-review.max-repairs` times, and the script with the
       fewest breaks is kept. A failed review or repair is logged and never fails the comic. A redraw copies the script
       and skips the review.
    3. Character names in the script are matched to the scene's cast first, then to the whole book, by canonical name
       or alias. A name that matches nothing stays on the panel without a reference image and is logged. Dialog lines
       and source quotes are located in the scene text: an exact or tolerant match takes the wording from the book; an
       approximate match keeps the model's quote with the passage's offsets; a quote that is not found keeps no
       offsets. A dialog line holds only the spoken words: the script model leaves out narration such as "said Scrooge"
       and joins the parts of a speech it interrupts, so such a line is usually matched approximately and its offsets
       cover its longest matching part. Names left in the English fields are replaced with "someone" before they
       reach the image model.
    4. Portraits of the matched characters at the scene's start are requested at once through
       `PortraitService.ensurePortrait`, which reuses a READY or running portrait, or queues one (waiting for a base
       that is still being drawn). A character whose portrait fails is drawn without a reference image, from a
       text description instead: the book's appearance, clothing and role at the scene's start. A person the
       catalogue does not know is described by the script once and drawn the same way in every panel.
    5. `DRAWING_BACKGROUND`: [`BackgroundPlanner`](src/main/java/com/highlight/service/support/BackgroundPlanner.java)
       picks the plates (`comic_background`), at most `max-backgrounds`: every location gets a primary plate facing
       its back wall (or its most used side when no panel faces back); another side gets a plate when a panel wider
       than a close-up shows it, most used first. Primary plates are drawn from text in 16:9 in parallel; a
       secondary plate is drawn from its primary plate ("the same room, camera turned to the front wall"), so both
       show one room. A panel uses its view's plate; without one it uses its location's primary plate, unless that
       shows the opposite side, then none. A failed plate is logged and its panels are drawn without it. Meanwhile every character whose
       look differs from their READY portrait gets a **scene look** image: an edit of the portrait into the scene's
       clothes, features and props, or, when the scene changes their body (a child where the portrait shows an adult),
       a new reference drawn from the look's text. A failed look is logged; its panels use the portrait with the look
       as text. A character without a portrait gets the look as text only.
    6. `DRAWING_PANELS` (every image of a comic, background and looks included, uses the comic's `imageModel`): every
       panel is one job on the `portrait-N` executor, so comics and portraits share
       `image.parallelism`. The anchor of each view (its first panel wider than a close-up) is drawn first; the
       other panels of the view follow in parallel with the anchor's newest READY image as a reference for the room
       and the people (a regenerated panel uses it too). A panel never gets an anchor or plate of another place or the
       opposite side. The prompt ([`ComicPrompts`](src/main/java/com/highlight/service/support/ComicPrompts.java))
       sends the panel's plate as image 1, then the anchor, then each character's scene look or portrait, refers to
       characters only as "person A/B/C", gives the location's room layout and the side the camera faces, asks for the panel's shot and aspect ratio,
       and asks for a full-bleed image at the start and the end (page layout words such as "comic page" are stripped
       from the style).
    7. **Check and repair** ([`PanelReviewLoop`](src/main/java/com/highlight/service/support/PanelReviewLoop.java),
       when `highlight.comic.review.enabled`): every drawn panel is reviewed by Claude with vision
       ([`ClaudePanelReviewClient`](src/main/java/com/highlight/ai/ClaudePanelReviewClient.java)) against a checklist
       built from its script: who is in it, each person's face, outfit and details (features and props) as separate
       items, the action, the camera's wall and room layout, and no text, frame or malformed bodies. Faces and outfits
       are compared with the reference image, not with their description. The review also finds the heads, and
       [`FaceChecker`](src/main/java/com/highlight/service/support/FaceChecker.java) compares enlarged close-ups of each
       drawn and reference head in a call of its own
       ([`ClaudeFaceReviewClient`](src/main/java/com/highlight/ai/ClaudeFaceReviewClient.java)), because a small face in
       a whole panel is passed too easily: a drifted face is a MAJOR failure, a different one CRITICAL, and either draws
       the panel again. Hidden, very small or missing heads and people without a reference are skipped and noted; the
       panel review's verdict on them stands. Each item passes or fails as CRITICAL, MAJOR
       or MINOR, and the score is computed from the failures: 100 less 50, 25 or 5 points each, at least 0. A drawing
       with no critical failure and at least `accept-score` is kept; at 80 that is no major failure either and at most
       four minor ones. Otherwise the next attempt edits the drawing when the
       review names one fix (clothing, a prop, removing text or a frame), or draws the panel again told the faults,
       up to `max-attempts` drawings per panel, or until the comic's image cost reaches `max-image-cost-per-comic`.
       The best drawing is kept (no critical failure first, then the fewest points lost). A failed review keeps the drawing
       unreviewed; a panel never fails because of its review. Every attempt is stored in `comic_panel_attempt` with
       its score, verdicts, fix and costs, but only the kept drawing is stored as a file. A regenerated panel goes
       through the same loop.
    8. Every drawn image, background included, goes through
       [`FrameDetector`](src/main/java/com/highlight/service/support/FrameDetector.java), which finds frame lines,
       margins and plain bands from the pixels. A thin frame is cropped away (the image is then a few percent
       smaller, at the same aspect ratio); a frame that cannot be cropped without losing more than 8% of the drawing,
       such as a plain band across the top, makes one more Gemini call, and its image is kept even if it is framed too.
       Both calls are billed to the image. [`QuietRegionFinder`](src/main/java/com/highlight/service/support/QuietRegionFinder.java)
       then stores the panel's `bubbleArea`.
    9. The comic becomes `READY` when every panel has finished, or `FAILED` with the first error when all panels
       failed. A regenerated panel that succeeds makes such a comic `READY` again. Regeneration is allowed only once
       the comic is `READY` or `FAILED` (**409** otherwise).
    10. Files are `<root>/book<bookId>/comic_<comicId>_bg_<location>_<facing>.<ext>`, `comic_<comicId>_look_<characterId>.<ext>` and
       `comic_<comicId>_p<index>_v<version>.<ext>`.
- **Narration** ([`NarrationServiceImpl`](src/main/java/com/highlight/voice/service/impl/NarrationServiceImpl.java),
  package [`voice`](src/main/java/com/highlight/voice)):
    1. The script writes `narration` per panel (a verbatim passage of the scene's narration, required for a panel
       without dialog, located in the book like the other quotes) and `delivery` per line (1–2 English audio
       directions). Comics scripted before this have neither and play with neutral delivery.
    2. `GET /api/comics/{id}/narration` builds the segments in playback order
       ([`NarrationSegments`](src/main/java/com/highlight/voice/service/support/NarrationSegments.java)): per panel its
       narration, then its lines. A line says what the lettering of the panel's current image says, so edits change
       it; an emptied line is skipped. Each segment's SHA-256 of voice, model, delivery and text is compared with its
       clip's (`comic_audio_clip`): no clip is `MISSING`, a different hash `STALE`.
    3. `POST` (only for a READY comic, and only with an API key; **409** otherwise) casts voices, queues a clip for
       every missing, stale or failed segment, deletes clips of segments that are gone, and runs one ElevenLabs call
       per clip on the `speech-N` executor (`highlight.voice.parallelism`). When speaking characters have no voice
       and casting is enabled, the comic is `CASTING` first: on the single `voice-casting-1` thread (so characters of
       one book never get the same voice),
       [`AiVoiceCaster`](src/main/java/com/highlight/voice/service/support/AiVoiceCaster.java) casts them all at once:
       Claude (`highlight.voice.casting.model`) plans 1–3 searches per character from its name, sex, appearance and
       role observations, the book's setting and language, and up to 5 of its lines in the comic;
       `GET /v1/shared-voices` runs them, most used voices first (never filtered by language: any voice speaks any
       language, and Eleven v4 does not carry a voice's accent into another language), leaving out the narrator's
       voice and voices of the book's other characters; while fewer than `min-candidates` voices are found, looser
       searches add more (the first search without its text, then by gender alone); Claude then chooses one candidate per
       character by its description and writes a greeting in the book's language. The voice is added to the account
       (`POST /v1/voices/add/{owner}/{voice}`) and saved on `book_character` with its name, description, reason and
       greeting. Characters still without a voice, also when casting fails, get one from
       [`VoiceCaster`](src/main/java/com/highlight/voice/service/support/VoiceCaster.java): the voice of its sex's pool
       that the fewest other characters of the book have; `UNDEFINED` sex uses the neutral pool. A speaker outside the
       catalogue gets a neutral voice chosen by name, narration the narrator's voice.
    4. [`ElevenLabsSpeechClient`](src/main/java/com/highlight/voice/ai/ElevenLabsSpeechClient.java) sends the delivery
       as audio tags in front of the text (`[whispers] [frightened] ...`) to
       `/v1/text-to-speech/{voice}/with-timestamps` and takes the clip's duration from the character alignment.
       A failed call marks only that clip `FAILED`; voicing again retries it. Clips queued or generating at a restart
       are marked `FAILED` by [`InterruptedVoiceRecovery`](src/main/java/com/highlight/voice/service/support/InterruptedVoiceRecovery.java).
    5. Files are `<root>/book<bookId>/comic_<comicId>_p<index>_n.mp3` (narration) and `comic_<comicId>_p<index>_l<line>.mp3`,
       overwritten when regenerated and removed with the comic. Each clip stores its billed characters and cost
       (`highlight.voice.pricing`); it is not added to the comic's or book's totals.
- **Character voices** ([`CharacterVoiceServiceImpl`](src/main/java/com/highlight/voice/service/impl/CharacterVoiceServiceImpl.java)):
  `POST /api/characters/{id}/voice` (optional `prompt`) has `AiVoiceCaster` choose a different voice synchronously
  (up to a minute; **409** without an API key or with casting off, **502** when no voice fits);
  `DELETE` forgets the voice (the ElevenLabs account is left as it is), so the character's clips go stale and the next
  voicing casts it again; `GET .../voice/sample` synthesizes the greeting (or `highlight.voice.default-greeting`) on
  first play and keeps it as `<root>/book<bookId>/char_<characterId>_voice_<hash>.mp3`. Casting tokens are logged,
  not priced.
- **Cost:** after every call, [`CostCalculator`](src/main/java/com/highlight/service/support/CostCalculator.java) prices
  the API-reported `input_tokens` / `output_tokens` (thinking included) with the configured rates. A call whose prompt
  exceeds `long-context-threshold` is priced entirely at the long-context rates. Totals accumulate on the book as the
  job runs. Image calls are priced the same way and summed in `imageCostUsd`: portraits with `highlight.image.pricing`,
  comic images with the price of the comic's own model in `highlight.comic.image.models` (recorded as `imageModel` on
  the comic and `model` on each image; a comic whose model is no longer listed falls back to the default), while
  `costUsd` keeps covering the Claude calls, including portrait descriptions and panel reviews (priced with
  `highlight.comic.review.pricing`). The comic script is priced with
  `highlight.comic.script-pricing` (when the fallback model answers, this is only an estimate). Every comic also keeps
  its own totals, which are added to the book's (only `ComicRepository.addUsage` changes them, so concurrent image jobs
  never overwrite each other's sums). These are estimates; the Anthropic Console
  and Google's billing are the source of truth.
- **Error handling:**
    - Unsupported extension or unparseable file → **400**; unknown id → **404**; file over the size limit → **413**.
    - A comic prompt that matches no scene → **422**; a refused or empty scene selection → **502**.
    - Comic requests, portrait requests and edits for a book that is not `GENERATING_CHARACTERS` or `READY`, an edit of a portrait
      that is not READY, or a look requested while the base portrait is still being generated → **409**.
    - The SDK retries transient API errors (`max-retries`).
    - Any other job failure, including a refusal or truncated model output from any of the calls, sets the book to
      `FAILED` with `errorMessage`. Nothing is retried automatically.

## Configuration (`application.yml`)

| Key                                                                      | Purpose                                                                                                                            |
|--------------------------------------------------------------------------|------------------------------------------------------------------------------------------------------------------------------------|
| `spring.application.name`                                                | Application name (no env-var override, `highlight-backend`)                                                                        |
| `spring.datasource.url`                                                  | PostgreSQL JDBC URL (`DB_URL`, default `jdbc:postgresql://localhost:5432/highlight`)                                               |
| `spring.datasource.username`                                             | DB user (`DB_USERNAME`, default `highlight`)                                                                                       |
| `spring.datasource.password`                                             | DB password (`DB_PASSWORD`, default empty)                                                                                         |
| `spring.jpa.hibernate.ddl-auto`                                          | `none`; the schema is owned by Flyway (no env-var override)                                                                        |
| `spring.servlet.multipart.max-file-size` / `max-request-size`            | Upload size limit (`MAX_UPLOAD_SIZE`, default `50MB`)                                                                              |
| `highlight.anthropic.api-key`                                            | **Required**: Claude API key (`ANTHROPIC_API_KEY`)                                                                                 |
| `highlight.anthropic.base-url`                                           | Claude API base URL (`ANTHROPIC_BASE_URL`, default `https://api.anthropic.com`)                                                    |
| `highlight.anthropic.model`                                              | Model for extraction and merge (`ANTHROPIC_MODEL`, default `claude-haiku-5-5`)                                                     |
| `highlight.anthropic.max-tokens`                                         | Output cap per call, thinking included (no env-var override, `32000`)                                                              |
| `highlight.anthropic.effort.character`                                   | Effort for character extraction and the character merge, `low`/`medium`/`high`/`xhigh`/`max` (no env-var override, `medium`)       |
| `highlight.anthropic.effort.scene`                                       | Effort for scene extraction and the world synthesis, same values (no env-var override, `medium`)                                   |
| `highlight.anthropic.timeout`                                            | Per-request timeout (no env-var override, `5m`)                                                                                    |
| `highlight.anthropic.max-retries`                                        | SDK retries for transient errors (no env-var override, `2`)                                                                        |
| `highlight.anthropic.pricing.input` / `output`                           | USD per 1M tokens for prompts up to the threshold (no env-var override, `0.10` / `0.50`)                                           |
| `highlight.anthropic.pricing.long-context-threshold`                     | Input tokens above which long-context rates apply (no env-var override, `100000`)                                                  |
| `highlight.anthropic.pricing.long-context-input` / `long-context-output` | USD per 1M tokens above the threshold (no env-var override, `0.50` / `2.50`)                                                       |
| `highlight.extraction.chunk-max-tokens`                                  | Estimated book tokens per character call, 1,000–900,000 (no env-var override, `70000`)                                             |
| `highlight.extraction.scene-chunk-max-tokens`                            | Estimated book tokens per scene call, 1,000–900,000; smaller finds more scenes (no env-var override, `10000`)                      |
| `highlight.extraction.concurrent-books`                                  | Books extracted in parallel (no env-var override, `2`)                                                                             |
| `highlight.extraction.scene-parallelism`                                 | Concurrent scene calls per book; at most `concurrent-books × scene-parallelism` model calls run at once (no env-var override, `4`) |
| `highlight.image.api-key`                                                | **Required**: Gemini API key (`GEMINI_API_KEY`)                                                                                    |
| `highlight.image.base-url`                                               | Gemini API base URL (`GEMINI_BASE_URL`, default `https://generativelanguage.googleapis.com`)                                       |
| `highlight.image.model`                                                  | Image model for portraits and edits (`GEMINI_IMAGE_MODEL`, default `gemini-3.1-flash-image`)                                       |
| `highlight.image.aspect-ratio`                                           | Aspect ratio of portraits (no env-var override, `3:4`)                                                                             |
| `highlight.image.timeout`                                                | Per-request timeout of image calls (no env-var override, `3m`)                                                                     |
| `highlight.image.parallelism`                                            | Portrait jobs running at once across all books (no env-var override, `4`)                                                          |
| `highlight.image.pricing.input` / `output`                               | USD per 1M image-model tokens (no env-var override, `0.30` / `30.00`)                                                              |
| `highlight.portrait.eager-count`                                         | Base portraits generated right after extraction; `0` generates only on request (no env-var override, `8`)                         |
| `highlight.portrait.min-scenes`                                          | Scenes a character needs to get an eager portrait (no env-var override, `2`)                                                      |
| `highlight.comic.script-model`                                           | Model that writes comic scripts (`ANTHROPIC_COMIC_MODEL`, default `claude-sonnet-5-5`)                                            |
| `highlight.comic.script-effort`                                          | Effort of the script call (no env-var override, `medium`)                                                                          |
| `highlight.comic.selection-effort`                                       | Effort of the scene selection on the extraction model (no env-var override, `medium`)                                             |
| `highlight.comic.script-pricing.*`                                       | USD per 1M tokens of the script model, same fields as `anthropic.pricing` (no env-var override, `2.00` / `10.00`, no long-context tier) |
| `highlight.comic.context-chars`                                          | Characters of book text sent before and after the scene (no env-var override, `1500`)                                             |
| `highlight.comic.concurrent-comics`                                      | Comics generated at once; their images share `image.parallelism` (no env-var override, `2`)                                      |
| `highlight.comic.max-backgrounds`                                        | Empty-location plates per comic, 1–4: one per place and camera side the wider panels show (`COMIC_MAX_BACKGROUNDS`, default `4`)  |
| `highlight.comic.image.model`                                            | Image model of new comics: background, scene looks and panels (`GEMINI_COMIC_IMAGE_MODEL`, default `gemini-3-pro-image`); must be listed in `models`, or the app does not start |
| `highlight.comic.image.models[*].name` / `.pricing.input` / `.pricing.output` | Image models a comic may be drawn with (a redraw can pick one) and their USD per 1M tokens (no env-var override; `gemini-3.1-flash-image` `0.30` / `30.00`, `gemini-3-pro-image` `2.00` / `120.00`, the Pro rates from third-party listings: check ai.google.dev/pricing) |
| `highlight.comic.script-review.enabled`                                  | Check the dialog of every new script and repair it (`COMIC_SCRIPT_REVIEW_ENABLED`, default `true`)                                  |
| `highlight.comic.script-review.model` / `.effort`                        | Claude model that reviews scripts (`ANTHROPIC_COMIC_SCRIPT_REVIEW_MODEL`, default `claude-sonnet-5-5`) and its effort (no env-var override, `medium`) |
| `highlight.comic.script-review.pricing.*`                                | USD per 1M tokens of the script review model, same fields as `anthropic.pricing` (no env-var override, `2.00` / `10.00`)            |
| `highlight.comic.script-review.max-repairs`                              | Repairs of one script, 0–3; `0` only logs the review (no env-var override, `2`)                                                     |
| `highlight.comic.review.enabled`                                         | Check every drawn panel and edit or redraw it (`COMIC_REVIEW_ENABLED`, default `true`)                                              |
| `highlight.comic.review.model` / `.effort`                               | Claude model with vision that reviews panels (`ANTHROPIC_COMIC_REVIEW_MODEL`, default `claude-sonnet-5-5`) and its effort (no env-var override, `medium`) |
| `highlight.comic.review.pricing.*`                                       | USD per 1M tokens of the review model, same fields as `anthropic.pricing` (no env-var override, `2.00` / `10.00`)                  |
| `highlight.comic.review.max-attempts`                                    | Drawings per panel, the first included, 1–5 (no env-var override, `3`)                                                             |
| `highlight.comic.review.accept-score`                                    | Least review score (0–100) of a drawing without critical failures that is kept at once (no env-var override, `80`)                 |
| `highlight.comic.review.max-image-cost-per-comic`                        | No more attempts once the comic's image cost reaches this many USD; `0` means no limit (no env-var override, `1.50`)               |
| `highlight.storage.root`                                                 | Folder for image files, one `book<id>` folder per book (`STORAGE_ROOT`, default `./data`)                                          |
| `highlight.voice.api-key`                                                | ElevenLabs API key; narration is off while empty (`ELEVENLABS_API_KEY`, default empty)                                             |
| `highlight.voice.base-url`                                               | ElevenLabs endpoint (`ELEVENLABS_BASE_URL`, default `https://api.elevenlabs.io`)                                                   |
| `highlight.voice.model`                                                  | Speech model; must support audio tags (`ELEVENLABS_MODEL`, default `eleven_v4`)                                                    |
| `highlight.voice.output-format`                                          | Audio format of the clips (no env-var override, `mp3_44100_128`)                                                                   |
| `highlight.voice.timeout`                                                | Timeout of one speech call (no env-var override, `2m`)                                                                             |
| `highlight.voice.parallelism`                                            | Speech calls at once across all comics; keep under the plan's concurrency limit (`ELEVENLABS_PARALLELISM`, default `3`)            |
| `highlight.voice.pricing.per-thousand-characters`                        | USD per 1000 characters sent (`ELEVENLABS_PRICE_PER_1K_CHARS`, default `0.10`)                                                     |
| `highlight.voice.narrator-voice-id`                                      | Voice of the narrator; **required** with an API key (`ELEVENLABS_NARRATOR_VOICE`, default `JBFqnCBsd6RMkjVDRZzb`, George)          |
| `highlight.voice.voices.male` / `.female` / `.neutral`                   | Fallback voice pools (`id`, `name`) characters are cast from by sex when Claude cannot cast them; each **required** non-empty with an API key (no env-var override; premade ElevenLabs voices, check them with `GET /v2/voices`) |
| `highlight.voice.casting.enabled`                                        | Claude chooses voices from the ElevenLabs voice library; `false` casts only from the pools (`VOICE_CASTING_ENABLED`, default `true`; library voices need a paid ElevenLabs plan) |
| `highlight.voice.casting.model`                                          | Claude model that plans the searches and chooses the voice (`ANTHROPIC_VOICE_MODEL`, default `claude-haiku-5-5`; `claude-sonnet-5-5` may judge subtle fits better at ~20× the token price) |
| `highlight.voice.casting.effort`                                         | Effort of both casting calls (no env-var override, `medium`)                                                                       |
| `highlight.voice.casting.search-page-size`                               | Voices fetched per library search, at most 100 (no env-var override, `20`)                                                         |
| `highlight.voice.casting.min-candidates`                                 | Looser searches run while a character has fewer voices than this; at most `max-candidates` (no env-var override, `10`)           |
| `highlight.voice.casting.max-candidates`                                 | Voices offered to Claude per character (no env-var override, `25`)                                                                 |
| `highlight.voice.default-greeting`                                       | Test phrase of a voice without a greeting; `%s` is the name (no env-var override, `Hi! My name is %s.`)                            |

Keep all three `pricing` blocks in sync with the configured models; check the image rates against ai.google.dev/pricing.
The art style is not a config key: it is the `prompt` of the `image_style` row with the lowest id, seeded by
`V5__character_portraits.sql`. Update that row to change the style.

## Build and verify

From this directory:

```bash
mvn -B clean verify
```

Tests need no database or API key; the Claude, Gemini and ElevenLabs clients are tested against WireMock.

## Runtime

Normal operation needs a reachable PostgreSQL database, `ANTHROPIC_API_KEY`, `GEMINI_API_KEY` and a writable storage
folder:

```bash
export DB_URL=jdbc:postgresql://localhost:5432/highlight
export DB_USERNAME=highlight
export DB_PASSWORD=...
export ANTHROPIC_API_KEY=...
export GEMINI_API_KEY=...
export STORAGE_ROOT=/path/to/images
export ELEVENLABS_API_KEY=...   # optional: enables narration
java -jar target/highlight-backend-0.0.1-SNAPSHOT.jar
```

Example flow:

```bash
curl -F file=@pride-and-prejudice.epub http://localhost:8080/api/books
```

```bash
curl http://localhost:8080/api/books/1
```

```bash
curl http://localhost:8080/api/books/1/characters
```

```bash
curl "http://localhost:8080/api/books/1/scenes?dialogOnly=true"
```

```bash
curl http://localhost:8080/api/books/1/setting
```

```bash
curl http://localhost:8080/api/characters/5/portraits
```

```bash
curl -X POST -H 'Content-Type: application/json' -d '{"prompt":"give her a straw bonnet"}' http://localhost:8080/api/portraits/10/edits
```

```bash
curl -o portrait.png http://localhost:8080/api/portraits/10/image
```

```bash
curl -X POST -H 'Content-Type: application/json' -d '{"prompt":"first meeting of Elizabeth and Darcy"}' http://localhost:8080/api/books/1/comics
```

```bash
curl http://localhost:8080/api/comics/1
```

```bash
curl -X POST http://localhost:8080/api/comics/1/narration
```

```bash
curl http://localhost:8080/api/comics/1/narration
```

`mvn -B spring-boot:run` works as a local-dev shortcut. A typical 100–120k-word novel takes 2–3 character chunks plus
15–20 scene chunks (`chunksTotal` counts both) and costs about $0.08–0.16 at the default Haiku rates (the text is read
twice, once by each pass; thinking tokens are billed as output, so `medium` effort on both passes adds a few
cents). Text in Cyrillic script (such as Ukrainian) needs roughly twice as many tokens. The 8 eager portraits add roughly
$0.3–0.6 per book at the default image rates. A comic costs roughly $0.4–1 with `gemini-3.1-flash-image` and
$1.3–3 with `gemini-3-pro-image` (about $0.14 per Pro image): about $0.05 for the Sonnet script, up to 14 images
(up to 4 background plates and panels), one scene look per character whose portrait does not fit the scene, one more image per panel
drawn again for a frame or by the review loop, about $0.04 per panel review with its face checks, plus any portraits it has to generate.
`highlight.comic.review.max-image-cost-per-comic` caps the extra attempts, not the first drawings.
Narration bills only characters: a strip of 6 panels speaks roughly 400–800 characters (audio tags included), so a few
cents at the default rate; only changed lines are billed again.

## Project layout

| Area                     | Location                                                                                                                                                                                                                                                                                           |
|--------------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Entry                    | [`Application.java`](src/main/java/com/highlight/Application.java)                                                                                                                                                                                                                                 |
| Config                   | [`AppConfig`](src/main/java/com/highlight/config/AppConfig.java), [`AnthropicProperties`](src/main/java/com/highlight/config/AnthropicProperties.java), [`ExtractionProperties`](src/main/java/com/highlight/config/ExtractionProperties.java), [`ImageProperties`](src/main/java/com/highlight/config/ImageProperties.java), [`PortraitProperties`](src/main/java/com/highlight/config/PortraitProperties.java), [`StorageProperties`](src/main/java/com/highlight/config/StorageProperties.java), [`ComicProperties`](src/main/java/com/highlight/config/ComicProperties.java) |
| HTTP layer               | [`controller/`](src/main/java/com/highlight/controller)                                                                                                                                                                                                                                            |
| Parsing                  | [`parser/`](src/main/java/com/highlight/parser)                                                                                                                                                                                                                                                    |
| Image calls              | [`GeminiImageClient`](src/main/java/com/highlight/ai/GeminiImageClient.java), [`PortraitPrompts`](src/main/java/com/highlight/service/support/PortraitPrompts.java) |
| Comics                   | [`ComicServiceImpl`](src/main/java/com/highlight/service/impl/ComicServiceImpl.java), [`ComicSceneLoader`](src/main/java/com/highlight/service/support/ComicSceneLoader.java), [`ComicPrompts`](src/main/java/com/highlight/service/support/ComicPrompts.java), [`ScriptReviewLoop`](src/main/java/com/highlight/service/support/ScriptReviewLoop.java), [`ClaudeScriptReviewClient`](src/main/java/com/highlight/ai/ClaudeScriptReviewClient.java), [`PanelReviewLoop`](src/main/java/com/highlight/service/support/PanelReviewLoop.java), [`ClaudePanelReviewClient`](src/main/java/com/highlight/ai/ClaudePanelReviewClient.java), [`FaceChecker`](src/main/java/com/highlight/service/support/FaceChecker.java), [`FrameDetector`](src/main/java/com/highlight/service/support/FrameDetector.java), [`QuietRegionFinder`](src/main/java/com/highlight/service/support/QuietRegionFinder.java), [`ClaudeComicScriptClient`](src/main/java/com/highlight/ai/ClaudeComicScriptClient.java), [`ClaudeSceneSelectionClient`](src/main/java/com/highlight/ai/ClaudeSceneSelectionClient.java) |
| Narration                | [`voice/`](src/main/java/com/highlight/voice): [`VoiceController`](src/main/java/com/highlight/voice/controller/VoiceController.java), [`NarrationServiceImpl`](src/main/java/com/highlight/voice/service/impl/NarrationServiceImpl.java), [`VoiceCaster`](src/main/java/com/highlight/voice/service/support/VoiceCaster.java), [`AiVoiceCaster`](src/main/java/com/highlight/voice/service/support/AiVoiceCaster.java), [`CharacterVoiceController`](src/main/java/com/highlight/voice/controller/CharacterVoiceController.java), [`ClaudeVoiceCastingClient`](src/main/java/com/highlight/voice/ai/ClaudeVoiceCastingClient.java), [`ElevenLabsVoiceLibraryClient`](src/main/java/com/highlight/voice/ai/ElevenLabsVoiceLibraryClient.java), [`ElevenLabsSpeechClient`](src/main/java/com/highlight/voice/ai/ElevenLabsSpeechClient.java), [`VoiceProperties`](src/main/java/com/highlight/voice/config/VoiceProperties.java) |
| Portraits                | [`PortraitServiceImpl`](src/main/java/com/highlight/service/impl/PortraitServiceImpl.java), [`PortraitSubjectLoader`](src/main/java/com/highlight/service/support/PortraitSubjectLoader.java), [`FileSystemImageStorage`](src/main/java/com/highlight/service/support/FileSystemImageStorage.java) |
| Claude calls and prompts | [`ClaudeStructuredCaller`](src/main/java/com/highlight/ai/ClaudeStructuredCaller.java), [`ClaudeCharacterExtractionClient`](src/main/java/com/highlight/ai/ClaudeCharacterExtractionClient.java), [`ClaudeSceneExtractionClient`](src/main/java/com/highlight/ai/ClaudeSceneExtractionClient.java) |
| Services                 | [`service/`](src/main/java/com/highlight/service), [`service/impl/`](src/main/java/com/highlight/service/impl)                                                                                                                                                                                     |
| Extraction helpers       | [`service/support/`](src/main/java/com/highlight/service/support)                                                                                                                                                                                                                                  |
| Entities                 | [`entity/`](src/main/java/com/highlight/entity)                                                                                                                                                                                                                                                    |
| Repositories             | [`repository/`](src/main/java/com/highlight/repository)                                                                                                                                                                                                                                            |
| Schema                   | [`db/migration/`](src/main/resources/db/migration) (`V1__init.sql`, `V2__character_sex.sql`, `V3__scenes_setting_roles.sql`, `V4__extraction_phase_statuses.sql`, `V5__character_portraits.sql`, `V6__temporary_observations.sql`, `V7__comics.sql`, `V8__comic_panel_bubble_area.sql`, `V9__comic_continuity.sql`, `V10__comic_image_model.sql`, `V11__comic_panel_review.sql`, `V12__comic_backgrounds.sql`, `V13__comic_panel_lettering.sql`, `V14__deferred_foreign_key_checks.sql`, `V15__comic_narration.sql`, `V16__character_voice_details.sql`, `V17__book_archive.sql`)                                                                                                                                  |
