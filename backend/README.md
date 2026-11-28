# `highlight-backend`

Spring Boot **4.2.0** / **Java 21** REST API that ingests novels (EPUB, FB2, TXT) and uses a cheap Claude model (Claude
Haiku 5.5 by default) to build the material an illustration pipeline needs: a cited character catalogue, a scene index,
a location catalogue and the book's world setting. For each named character who speaks, acts or is described, it stores
name aliases, sex (`MALE`, `FEMALE` or `UNDEFINED` when the text doesn't make it clear), plus appearance, clothing and
role (occupation, social class) observations. Appearance and clothing are the priority, with each garment and accessory
as its own observation; role is limited to one occupation and one social class per character per chunk. Appearance and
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

For AI/agent conventions (rules, skills), see [`CLAUDE.md`](../CLAUDE.md).

## Behavior

- **Entry:** [`BookController`](src/main/java/com/highlight/controller/BookController.java) and [
  `CharacterController`](src/main/java/com/highlight/controller/CharacterController.java):
    - `POST /api/books` (multipart field `file`) parses and stores the book, then returns **202** with status
      `UPLOADED`.
    - `GET /api/books`, `GET /api/books/{id}` show status, progress (`chunksDone/chunksTotal`), tokens and `costUsd`.
    - `DELETE /api/books/{id}` deletes the book and everything extracted from it.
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
- **Startup:**
    - [`AnthropicProperties`](src/main/java/com/highlight/config/AnthropicProperties.java) and [
      `ExtractionProperties`](src/main/java/com/highlight/config/ExtractionProperties.java) are validated at bind time,
      as are [`ImageProperties`](src/main/java/com/highlight/config/ImageProperties.java), [
      `PortraitProperties`](src/main/java/com/highlight/config/PortraitProperties.java) and [
      `StorageProperties`](src/main/java/com/highlight/config/StorageProperties.java). The app does not start without
      `ANTHROPIC_API_KEY` and `GEMINI_API_KEY`.
    - [`FileSystemImageStorage`](src/main/java/com/highlight/service/support/FileSystemImageStorage.java) creates the
      storage root and fails startup if it is not writable.
    - Flyway applies [`db/migration`](src/main/resources/db/migration).
    - [`InterruptedExtractionRecovery`](src/main/java/com/highlight/service/support/InterruptedExtractionRecovery.java)
      marks books left in `UPLOADED`, `EXTRACTING_CHARACTERS` or `EXTRACTING_SCENES` as `FAILED`, because jobs run in
      memory and a restart interrupts them. Portraits left `PENDING` or `GENERATING` become `FAILED`. Books left in
      `GENERATING_CHARACTERS` become `READY`, because their extracted data is complete.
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
          Each call receives the complete character roster from the first pass and the location names used by earlier
          waves. Results are applied in chunk order, so `chunksDone` advances in steps of up to one wave. If a call
          fails, the rest of its wave is cancelled and the book is marked `FAILED`. The character merge and world
          synthesis below also run while the status is `EXTRACTING_SCENES`. It returns scenes (start/end quotes,
          summary, characters present, location, time, timeline shift) and up to 8 setting clues. Chunks are kept small
          because the model reports far fewer scenes than there are in a long excerpt. Each scene later drives a
          background, so the prompt asks for a new scene at every change of place or time and at every chapter marker,
          and it skips non-narrative text such as epigraphs.

       Descriptions and location names are always in English, while quotes stay in the book's language.
    3. [`QuoteLocator`](src/main/java/com/highlight/service/support/QuoteLocator.java) resolves each quote to offsets:
       an exact match first, then one tolerant of case, whitespace, quote marks and dashes. Character observation
       quotes also fall back to an approximate match: the longest run of consecutive words shared with the text (words
       whose endings differ still match), covering at least three words and half of the quote. Each such match is
       logged as `Quote matched approximately`; scene and setting quotes don't use this fallback.
    4. When there is more than one chunk, one more Haiku call groups the per-chunk characters into people.
    5. [`CharacterMerger`](src/main/java/com/highlight/service/support/CharacterMerger.java) assembles the final
       characters. A character's sex is the one known value its per-chunk candidates agree on, or `UNDEFINED` if none is
       known or they conflict.
    6. One **world synthesis** call turns all setting clues and location names into the book setting and merges location
       names that refer to the same place. [
       `LocationMerger`](src/main/java/com/highlight/service/support/LocationMerger.java) builds the locations and
       treats the answer defensively.
    7. [`SceneAssembler`](src/main/java/com/highlight/service/support/SceneAssembler.java) builds the scenes: offsets
       from the start and end quotes (falling back to the next scene's start or the chunk end), a first scene marked as
       continuing joins the previous chunk's last scene, and character names are matched to canonical names or aliases.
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
       `temporary` one. Such a fallback is marked `(later)` in the description prompt: Haiku takes only lasting traits from it (hair, eyes, build,
       permanent scars) and ignores temporary states such as injuries or bloodstained clothes, and it never layers
       garments that replace each other.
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
- **Cost:** after every call, [`CostCalculator`](src/main/java/com/highlight/service/support/CostCalculator.java) prices
  the API-reported `input_tokens` / `output_tokens` (thinking included) with the configured rates. A call whose prompt
  exceeds `long-context-threshold` is priced entirely at the long-context rates. Totals accumulate on the book as the
  job runs. Image calls are priced the same way with `highlight.image.pricing` and summed in `imageCostUsd`, while
  `costUsd` keeps covering the Claude calls, including portrait descriptions. These are estimates; the Anthropic Console
  and Google's billing are the source of truth.
- **Error handling:**
    - Unsupported extension or unparseable file → **400**; unknown id → **404**; file over the size limit → **413**.
    - Portrait requests and edits for a book that is not `GENERATING_CHARACTERS` or `READY`, an edit of a portrait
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
| `highlight.anthropic.effort.scene`                                       | Effort for scene extraction and the world synthesis, same values (no env-var override, `low`)                                      |
| `highlight.anthropic.timeout`                                            | Per-request timeout (no env-var override, `5m`)                                                                                    |
| `highlight.anthropic.max-retries`                                        | SDK retries for transient errors (no env-var override, `2`)                                                                        |
| `highlight.anthropic.pricing.input` / `output`                           | USD per 1M tokens for prompts up to the threshold (no env-var override, `0.10` / `0.50`)                                           |
| `highlight.anthropic.pricing.long-context-threshold`                     | Input tokens above which long-context rates apply (no env-var override, `100000`)                                                  |
| `highlight.anthropic.pricing.long-context-input` / `long-context-output` | USD per 1M tokens above the threshold (no env-var override, `0.50` / `2.50`)                                                       |
| `highlight.extraction.chunk-max-tokens`                                  | Estimated book tokens per character call, 1,000–900,000 (no env-var override, `70000`)                                             |
| `highlight.extraction.scene-chunk-max-tokens`                            | Estimated book tokens per scene call, 1,000–900,000; smaller finds more scenes (no env-var override, `20000`)                      |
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
| `highlight.storage.root`                                                 | Folder for image files, one `book<id>` folder per book (`STORAGE_ROOT`, default `./data`)                                          |

Keep both `pricing` blocks in sync with the configured models; check the image rates against ai.google.dev/pricing.
The art style is not a config key: it is the `prompt` of the `image_style` row with the lowest id, seeded by
`V5__character_portraits.sql`. Update that row to change the style.

## Build and verify

From this directory:

```bash
mvn -B clean verify
```

Tests need no database or API key; the Claude and Gemini clients are tested against WireMock.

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

`mvn -B spring-boot:run` works as a local-dev shortcut. A typical 100–120k-word novel takes 2–3 character chunks plus
5–10 scene chunks (`chunksTotal` counts both) and costs about $0.08–0.16 at the default Haiku rates (the text is read
twice, once by each pass; thinking tokens are billed as output, so `medium` effort on the character pass adds about a
cent). Text in Cyrillic script (such as Ukrainian) needs roughly twice as many tokens. The 8 eager portraits add roughly
$0.3–0.6 per book at the default image rates.

## Project layout

| Area                     | Location                                                                                                                                                                                                                                                                                           |
|--------------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Entry                    | [`Application.java`](src/main/java/com/highlight/Application.java)                                                                                                                                                                                                                                 |
| Config                   | [`AppConfig`](src/main/java/com/highlight/config/AppConfig.java), [`AnthropicProperties`](src/main/java/com/highlight/config/AnthropicProperties.java), [`ExtractionProperties`](src/main/java/com/highlight/config/ExtractionProperties.java), [`ImageProperties`](src/main/java/com/highlight/config/ImageProperties.java), [`PortraitProperties`](src/main/java/com/highlight/config/PortraitProperties.java), [`StorageProperties`](src/main/java/com/highlight/config/StorageProperties.java)                                                     |
| HTTP layer               | [`controller/`](src/main/java/com/highlight/controller)                                                                                                                                                                                                                                            |
| Parsing                  | [`parser/`](src/main/java/com/highlight/parser)                                                                                                                                                                                                                                                    |
| Image calls              | [`GeminiImageClient`](src/main/java/com/highlight/ai/GeminiImageClient.java), [`PortraitPrompts`](src/main/java/com/highlight/service/support/PortraitPrompts.java) |
| Portraits                | [`PortraitServiceImpl`](src/main/java/com/highlight/service/impl/PortraitServiceImpl.java), [`PortraitSubjectLoader`](src/main/java/com/highlight/service/support/PortraitSubjectLoader.java), [`FileSystemImageStorage`](src/main/java/com/highlight/service/support/FileSystemImageStorage.java) |
| Claude calls and prompts | [`ClaudeStructuredCaller`](src/main/java/com/highlight/ai/ClaudeStructuredCaller.java), [`ClaudeCharacterExtractionClient`](src/main/java/com/highlight/ai/ClaudeCharacterExtractionClient.java), [`ClaudeSceneExtractionClient`](src/main/java/com/highlight/ai/ClaudeSceneExtractionClient.java) |
| Services                 | [`service/`](src/main/java/com/highlight/service), [`service/impl/`](src/main/java/com/highlight/service/impl)                                                                                                                                                                                     |
| Extraction helpers       | [`service/support/`](src/main/java/com/highlight/service/support)                                                                                                                                                                                                                                  |
| Entities                 | [`entity/`](src/main/java/com/highlight/entity)                                                                                                                                                                                                                                                    |
| Repositories             | [`repository/`](src/main/java/com/highlight/repository)                                                                                                                                                                                                                                            |
| Schema                   | [`db/migration/`](src/main/resources/db/migration) (`V1__init.sql`, `V2__character_sex.sql`, `V3__scenes_setting_roles.sql`, `V4__extraction_phase_statuses.sql`, `V5__character_portraits.sql`, `V6__temporary_observations.sql`)                                                                                                                                  |
