# highlight design system

UI/UX styleguide for the highlight app: upload a novel, explore its cast, scenes and world, and turn a moment into a
short comic. The look is cosy, cartoonish and minimal: a harbour on paper, with the lighthouse at its centre.

"highlight" means both a short bright moment of a story (the comic) and a light standing high (the lighthouse). The
lighthouse is the logo, the home screen and the progress indicator. Its lamp yellow is the colour of everything
"highlighted".

## Files

| File | What it is |
|------|------------|
| [`styleguide.html`](styleguide.html) | The styleguide: principles, logo, colour, type, shape, icons, illustration, navigation, components, comics lettering, status copy, layout, motion, voice, accessibility, screens |
| [`prototype.html`](prototype.html) | Clickable, responsive prototype of the main screens (`#harbour`, `#upload`, `#book`, `#cast`, `#character`, `#scenes`, `#world`, `#comics`, `#new-comic`, `#comic`) |
| [`tokens.css`](tokens.css) | Design tokens as CSS custom properties; light ("Harbour by day") and dark ("Night watch") via `light-dark()` |
| [`components.css`](components.css) | Base styles and components: signpost nav, tab bar, buttons, fields, lamp switch, tags, cards, quotes, portholes, postcards, story line, progress, comic panels and bubbles, dropzone, notes, sheets |
| [`illustrations.js`](illustrations.js) | Icon sprite (`<svg class="ico"><use href="#i-name"/></svg>`) and SVG art (`HL.art.lighthouse`, `climb`, `mark`, `appIcon`, `bottle`, `waves`, `gulls`, placeholder `portrait` and `panel`) |

Open `styleguide.html` in a browser; everything is static. Fonts load from Google Fonts (Pangolin, Nunito, Literata;
all three cover Cyrillic for Ukrainian books).

## The rules in short

- **Paper and ink.** Cream surfaces, 2px ink outlines, uneven radii, hard offset shadows, faint paper grain.
- **One light.** `--lamp` marks the single thing to look at: highlighted quote text, the picked scene, the "Make comic" button. Never decoration, never text colour.
- **Real objects, plain words.** Signpost = navigation (current sign painted in its section colour, left-pointing sign = back), bottle = upload, spyglass = search, portholes = character avatars, luggage tags = tags, postcards = portraits. Button labels stay literal.
- **Cited, not invented.** Every trait, scene and panel shows its source quote. Inferred, temporary and imagined data is marked with dashed or tinted tags.
- **Calm motion.** Beam sweep, rope-pull progress, sign swing; everything stops under `prefers-reduced-motion`.

## Mapping to the backend

- Book statuses climb the lighthouse: `UPLOADED` → `EXTRACTING_CHARACTERS` → `EXTRACTING_SCENES` → `GENERATING_CHARACTERS` (book is usable) → `READY` ("Lamp lit"). `FAILED` shows the storm and `errorMessage`.
- Comic statuses: `PENDING`, `SCRIPTING`, `DRAWING_BACKGROUND`, `DRAWING_PANELS`, `READY`, `FAILED`; images still drawing show the beam placeholder (`.beam-wait`) instead of treating 404 as an error.
- Panels come without text. The frontend letters them: `.bubble` placed inside `bubbleArea` (fractions → `%`), tail toward the speaker; when `bubbleArea` is null, lines go below the panel. Dialog and source quote are always listed as text under the panel.
- Panel grid uses `aspect`: `WIDE` spans 6 of 6 tracks, `LANDSCAPE` 4, `SQUARE` 3, `PORTRAIT` 2; one column on phones.
- The UI palette matches the comic art style seeded in `image_style` (sage, mauve, ochre, terracotta, mint), so generated images and UI sit together.

Full status copy and API error wording are in the styleguide's "Statuses" section.
