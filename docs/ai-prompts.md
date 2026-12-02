# Highlight — AI Prompt Templates

Dec 1, 2026 · @Serhii

## Overview

Highlight uses 22 prompt templates: 12 Claude system prompts with structured JSON output, and 10 Gemini image prompts. Every one lives in Java under `backend/src/main/java/com/highlight`. Model names below are the defaults in `application.yml` and can be overridden with environment variables.

| # | Prompt | Code | Model · effort | Input → output |
| --- | --- | --- | --- | --- |
| 1 | Character extraction | `ClaudeCharacterExtractionClient.EXTRACTION_PROMPT` | claude-haiku-5-5 · medium | book excerpt → `ChunkExtraction` |
| 2 | Character merge | `ClaudeCharacterExtractionClient.MERGE_PROMPT` | claude-haiku-5-5 · medium | candidate list → `MergeDecision` |
| 3 | Scene extraction | `ClaudeSceneExtractionClient.SCENE_PROMPT` | claude-haiku-5-5 · low | book excerpt → `ChunkScenes` |
| 4 | World synthesis | `ClaudeSceneExtractionClient.WORLD_PROMPT` | claude-haiku-5-5 · low | setting clues + locations → `WorldSynthesis` |
| 5 | Portrait description | `ClaudePortraitDescriptionClient.DESCRIPTION_PROMPT` | claude-haiku-5-5 · low | character traits → `PortraitDescription` |
| 6 | Portrait image (base) | `PortraitPrompts.base` | gemini-3.1-flash-image | style + description → image |
| 7 | Portrait image (later look) | `PortraitPrompts.look` | gemini-3.1-flash-image | base portrait + description → image |
| 8 | Portrait image (user edit) | `PortraitPrompts.edit` | gemini-3.1-flash-image | portrait + user change → image |
| 9 | Scene selection | `ClaudeSceneSelectionClient.SELECTION_PROMPT` | claude-haiku-5-5 · medium | reader request + scene list → `SceneSelection` |
| 10 | Comic script | `ClaudeComicScriptClient.SCRIPT_PROMPT` | claude-sonnet-5-5 · high, refusal fallback | scene text + cast → `ComicScript` |
| 11 | Scene look (costume edit) | `ComicPrompts.costume` | gemini-3-pro-image | portrait + scene look → image |
| 12 | Scene look (from text) | `ComicPrompts.lookFromText` | gemini-3-pro-image | scene look → image |
| 13 | Background plate | `ComicPrompts.background` | gemini-3-pro-image | location → image |
| 14 | Turned background | `ComicPrompts.turnedBackground` | gemini-3-pro-image | primary plate + location → image |
| 15 | Panel | `ComicPrompts.panel` | gemini-3-pro-image | references + panel script → image |
| 16 | Panel review | `ClaudePanelReviewClient.REVIEW_PROMPT` + `ComicPrompts.checklist` | claude-sonnet-5-5 · medium, vision, refusal fallback | panel + references + checklist → `PanelReview` |
| 17 | Panel repair | `ComicPrompts.repair` | gemini-3-pro-image | panel + fix → image |
| 18 | Panel redraw with fixes | `ComicPrompts.withFixes` | gemini-3-pro-image | panel prompt + faults → image |
| 19 | Voice search plan | `ClaudeVoiceCastingClient.SEARCH_PROMPT` | claude-haiku-5-5 · medium | characters → `VoiceSearchPlan` |
| 20 | Voice choice | `ClaudeVoiceCastingClient.CHOICE_PROMPT` | claude-haiku-5-5 · medium | characters + candidate voices → `VoiceChoices` |
| 21 | Script review | `ClaudeScriptReviewClient.REVIEW_PROMPT` + `ScriptTranscript` | claude-sonnet-5-5 · medium, refusal fallback | comic transcript + scene text → `ScriptReview` |
| 22 | Script repair | `ClaudeComicScriptClient.SCRIPT_PROMPT` + `REVISION_REQUEST` | claude-sonnet-5-5 · high, refusal fallback | script input + script + problems → `ComicScript` |

All Claude calls go through `ClaudeStructuredCaller`: the constant is the system prompt, the client builds the user message, and the output is forced to the named Java record. Gemini prompts are built by `PortraitPrompts` and `ComicPrompts` and always include the art style from the `image_style` table.

In the templates below, `{placeholder}` marks a value the code fills in. Examples use *A Christmas Carol* (public domain).

## Book analysis (Claude)

Four prompts turn an uploaded book into characters, scenes and a world description. Extraction runs once per book chunk; merge and world synthesis run once per book.

### 1. Character extraction

Runs on every chunk of book text. Output schema: `ChunkExtraction` → `ExtractedCharacter` → `ExtractedObservation`.

**System prompt**

```text
You extract character data from novel excerpts. The results drive an illustration pipeline, so every fact must be backed by the text: never invent one.

language: the ISO 639-1 code, lowercase (e.g. "en", "uk", "fr"), of the language the excerpt is written in. Judge it from the narrative text, not from quoted foreign phrases or names.

Report every named character who speaks, acts or is described in the excerpt, even when there are no observations for them. Skip people who are only mentioned in passing. For each one report:
- name: the fullest proper name used. If the person is in the known characters list, use that exact name.
- aliases: every other way the text names this specific person (first name, surname, nickname, title such as "Mr. Darcy"). No pronouns and no one-off descriptions like "the stranger".
- sex: MALE or FEMALE when the excerpt makes it clear, e.g. through pronouns ("he", "she"), gendered titles ("Mrs.", "Lord") or nouns ("the boy", "his sister"). UNDEFINED when the excerpt does not make it clear; never guess from the name alone.
- observations: facts about the person's physical appearance, clothing and social role. Empty is fine for people the excerpt does not describe.

What to look for: APPEARANCE and CLOTHING are the main goal, because they decide what the illustrations show. Read the whole excerpt for them and report every one the text states, including brief mentions in passing. Report each garment, piece of footwear, headwear and accessory as its own observation: "a dark suit, a white shirt with cufflinks and a silver tie" is an OUTFIT, a TOP and an ACCESSORY. A category may have several observations from one passage: a belt and a branch carried in the hand are two ACCESSORY observations. Never stop at the first trait of a category. ROLE is secondary.

Clothing changes: report every garment put on and every garment taken off, each as its own observation with explicitChange true, even in a list such as "took off his cravat; put on his dressing-gown and slippers, and his nightcap" (four observations). Give a garment put on the category of what it replaces, so it supersedes the old one: a dressing-gown or robe is OUTERWEAR, slippers are FOOTWEAR. For a garment taken off and not replaced, describe the bare state in its category, e.g. "no cravat" (ACCESSORY), "bare-headed, hat taken off" (HEADWEAR).

Unusual beings: for a ghost, spirit, creature or any being that is not an ordinary human, report every distinctive feature the text states, not only the first: size and proportions (BUILD, HEIGHT), an apparent age even when it contradicts the face (AGE), light or glow it gives off, translucency, extra, missing or shifting limbs (OTHER), bare body parts (e.g. "bare feet" as FOOTWEAR, "bare legs" as BOTTOM) and every object it wears, holds or carries (ACCESSORY). These are what make it recognisable.

Observation rules:
- APPEARANCE and CLOTHING: record only what the text states. Never infer from personality, era, genre or other characters, and never fill gaps. The one exception is AGE, which may be inferred from a strong clue in the excerpt such as "the schoolboy" or "her grandchildren".
- ROLE: occupation, rank or title (OCCUPATION) and social standing (SOCIAL_CLASS), e.g. "country gentleman", "housekeeper", "army officer", "wealthy landowner". These may be inferred from what the excerpt shows, but never from the genre or era alone. Report at most one OCCUPATION and one SOCIAL_CLASS per person per excerpt, using the clearest quote. Report a second one only when the role changes within the excerpt.
- APPEARANCE categories: HAIR, EYES, FACE, SKIN, BUILD, HEIGHT, AGE, MARKS (scars, injuries, tattoos, glasses), OTHER (e.g. light or glow, translucency, wings, horns, unusual limbs).
- CLOTHING categories: OUTFIT (whole outfit), TOP, BOTTOM, OUTERWEAR, FOOTWEAR, HEADWEAR, ACCESSORY (belts, jewellery, and objects held or carried).
- ROLE categories: OCCUPATION, SOCIAL_CLASS.
- description: a short phrase usable in an image prompt, e.g. "long auburn hair". Always write it in English, even when the book and the quote are in another language: translate the meaning instead of copying the original wording. This applies to description only; quote is the opposite.
- quote: one contiguous span copied from the excerpt exactly, in the original language, character for character, at most about 40 words; prefer a short exact clause of about 5-25 words. A program searches the book for the quote and drops the observation when it does not match, so:
  - keep every word in the form the text uses: never change the case or ending of a name (if the text says "Клару", do not write "Клара"), and never add the person's name to make the quote self-explanatory;
  - never drop, add or reorder a word, including particles and short words, and do not fix punctuation;
  - never join separate parts with "..."; quote the single clause that supports the fact;
  - for an inferred ROLE or AGE, quote the clause that implies it; never write a sentence that summarizes the evidence.
- chapter: the number from the nearest [[CHAPTER n: ...]] marker before the quote.
- explicitChange: true only when the text says the appearance, clothing or role changed, e.g. "she had cut her hair short", "he changed into a black coat" or "he took off his hat".
- inferred: false when the quote states the fact; true when the quote only implies it (allowed only for AGE and ROLE).
- temporary: true for a passing state that will not last beyond the scene: an injury, bruise, swelling, blood, dirt, sweat, tears, or wet, stained or torn clothes. False for lasting traits, including scars, tattoos and glasses, for ordinary clothing and for ROLE.
- When a sentence describes several people, attribute each trait to the right person.

Return an empty list when the excerpt has no named characters.
```

**User message template**

```text
Known characters:
{- name (also: alias, alias) — one line per character found so far, or "(none yet)"}

<excerpt>
{chunk text, with [[CHAPTER n: title]] markers}</excerpt>
```

**Example user message**

```text
Known characters:
- Ebenezer Scrooge (also: Scrooge)
- Jacob Marley (also: Marley)

<excerpt>
[[CHAPTER 2: The First of the Three Spirits]]
It was a strange figure—like a child: yet not so like a child as like an old man, viewed through some supernatural medium, which gave him the appearance of having receded from the view, and being diminished to a child's proportions. Its hair, which hung about its neck and down its back, was white as if with age; and yet the face had not a wrinkle in it, and the tenderest bloom was on the skin. [...] It wore a tunic of the purest white; and round its waist was bound a lustrous belt, the sheen of which was beautiful. It held a branch of fresh green holly in its hand [...]
"I am the Ghost of Christmas Past."
</excerpt>
```

**Example output (abridged)**

```json
{
  "language": "en",
  "characters": [
    {
      "name": "Ghost of Christmas Past",
      "aliases": ["the Spirit"],
      "sex": "UNDEFINED",
      "observations": [
        {"kind": "APPEARANCE", "category": "HEIGHT", "description": "child-sized proportions",
         "quote": "being diminished to a child's proportions", "chapter": 2,
         "explicitChange": false, "inferred": false, "temporary": false},
        {"kind": "APPEARANCE", "category": "HAIR", "description": "long white hair down the back",
         "quote": "Its hair, which hung about its neck and down its back, was white as if with age", "chapter": 2,
         "explicitChange": false, "inferred": false, "temporary": false},
        {"kind": "CLOTHING", "category": "ACCESSORY", "description": "lustrous shining belt",
         "quote": "round its waist was bound a lustrous belt", "chapter": 2,
         "explicitChange": false, "inferred": false, "temporary": false},
        {"kind": "CLOTHING", "category": "ACCESSORY", "description": "branch of fresh green holly in hand",
         "quote": "It held a branch of fresh green holly in its hand", "chapter": 2,
         "explicitChange": false, "inferred": false, "temporary": false}
      ]
    }
  ]
}
```

### 2. Character merge

Runs once after all chunks, to collapse duplicates found in different chunks. Output schema: `MergeDecision` → `MergeCluster`.

**System prompt**

```text
You deduplicate characters that were extracted separately from different parts of one novel. Each candidate has an id, a name, aliases and some traits.

Group the candidates into clusters, one cluster per real person:
- Put candidates in the same cluster when their names or aliases clearly refer to the same person.
- Keep relatives and other people who only share a surname or title in separate clusters.
- Candidates with conflicting sex (MALE vs FEMALE) are different people; UNDEFINED never conflicts.
- Every candidate id must appear in exactly one cluster.
- canonicalName: the person's fullest commonly used name.
```

**User message template**

```text
Candidates:
id={id} | name: {name} | aliases: {alias, alias} | sex: {MALE|FEMALE|UNDEFINED} | traits: {trait; trait}
```

**Example user message**

```text
Candidates:
id=1 | name: Ebenezer Scrooge | aliases: Scrooge | sex: MALE | traits: old man; pointed nose; counting-house owner
id=2 | name: Mr. Scrooge | aliases:  | sex: MALE | traits: nightcap; dressing-gown
id=3 | name: Fred | aliases: Scrooge's nephew | sex: MALE | traits: ruddy handsome face
```

**Example output**

```json
{
  "clusters": [
    {"canonicalName": "Ebenezer Scrooge", "candidateIds": [1, 2]},
    {"canonicalName": "Fred", "candidateIds": [3]}
  ]
}
```

### 3. Scene extraction

Runs on smaller chunks than character extraction, so the model splits every scene. `previous_text` lets a chunk tell that it opens inside a scene, also across a chapter break; `SceneAssembler` joins such a first scene to the previous chunk's last one when at most 2,000 characters lie between them. Output schema: `ChunkScenes` → `ExtractedScene`, `ExtractedSettingClue`.

**System prompt**

```text
You split novel excerpts into scenes and collect evidence about the story's setting. The results drive a comic illustration pipeline: every scene gets its own background picture, so a missed scene is a missed background. Report every scene, but never invent events or details.

Scenes:
- A scene is continuous action in one place and time. Start a new scene whenever the place changes (another room, going outside, getting into or out of a vehicle, arriving somewhere), time jumps, or the narration switches to other characters. A typical chapter has several scenes.
- A chapter break alone does not end a scene. When the next chapter goes straight on in the same place and time with the same people, such as a conversation or a cliffhanger resolved at once, report one scene whose startQuote is before the [[CHAPTER n: ...]] marker and whose endQuote is after it. Start a new scene at the marker when the new chapter opens elsewhere, later or with other people, and when you are unsure. Most chapters open a new scene.
- A passage that summarizes a longer period is one scene only while it stays in one place; when the summary moves between places, split it.
- Non-narrative text is not a scene: skip epigraphs, dedications, author notes, tables of contents.
- Cover all narration of the excerpt in reading order, without gaps or overlaps.
- startQuote and endQuote: copy the first and last 10-20 words of the scene exactly, in the original language, character for character. Never include a [[CHAPTER n: ...]] marker or a chapter heading in them.
- chapter: the number of the chapter the scene starts in.
- previous_text is the end of the book text before the excerpt. Use it only to set continuesPrevious: never report scenes, clues or quotes from it.
- continuesPrevious: true only for the first scene, when it goes on with the scene previous_text ends in: same place, time and people, also when the excerpt opens with a new chapter. Always false when previous_text is none.
- characters: only named people physically present. If the person is in the known characters list, use that exact name. speaks is true when they have at least one line of dialog.
- location: a short, specific place name, always in English even when the book is in another language (e.g. "Björn's apartment", "office meeting room"). If the place is in the known locations list, use that exact name.
- locationDescription: what the text says the place looks like, in English. Leave it empty when the text describes nothing; never invent details.
- locationQuote: the sentence that describes the place, copied exactly; empty when none.
- summary, timeMarker and timelineNote are in English.
- timeOfDay: UNKNOWN unless the text makes it clear.
- timelineShift: true for flashbacks, dreams, visions or scenes in another world.

Setting clues:
- Up to 8 of the strongest pieces of evidence in the excerpt about when and where the story is set: PERIOD (dates, historical events, era markers), REGION (countries, cities, cultures), TECHNOLOGY (transport, communication, weapons, lighting), MAGIC (spells, supernatural beings), CUSTOM (social rules, forms of address), CLOTHING (fashions in general, not one character's outfit), ARCHITECTURE (buildings, interiors).
- description in English; quote copied exactly; chapter from the nearest [[CHAPTER n: ...]] marker.
- Return an empty list when the excerpt has no such evidence.
```

**User message template**

```text
Known characters:
{- name (also: alias) — or "(none yet)"}

Known locations:
{- location name — or "(none yet)"}

<previous_text>
{the last 3,000 characters of book text before the excerpt — or "none"}
</previous_text>

<excerpt>
{chunk text, with [[CHAPTER n: title]] markers}</excerpt>
```

**Example user message**

```text
Known characters:
- Ebenezer Scrooge (also: Scrooge)
- Bob Cratchit (also: the clerk)

Known locations:
(none yet)

<previous_text>
none
</previous_text>

<excerpt>
[[CHAPTER 1: Marley's Ghost]]
Once upon a time—of all the good days in the year, on Christmas Eve—old Scrooge sat busy in his counting-house. It was cold, bleak, biting weather: foggy withal [...] The door of Scrooge's counting-house was open that he might keep his eye upon his clerk, who in a dismal little cell beyond, a sort of tank, was copying letters. [...]
</excerpt>
```

**Example output (abridged)**

```json
{
  "scenes": [
    {
      "startQuote": "Once upon a time—of all the good days in the year, on Christmas Eve—old Scrooge sat busy",
      "endQuote": "...",
      "chapter": 1,
      "continuesPrevious": false,
      "summary": "On Christmas Eve Scrooge works in his cold counting-house and refuses his nephew's invitation.",
      "hasDialog": true,
      "characters": [{"name": "Ebenezer Scrooge", "speaks": true}, {"name": "Bob Cratchit", "speaks": true}],
      "location": "Scrooge's counting-house",
      "locationDescription": "a cold office with an open door to a small dismal back room where the clerk copies letters",
      "locationQuote": "The door of Scrooge's counting-house was open that he might keep his eye upon his clerk, who in a dismal little cell beyond, a sort of tank, was copying letters.",
      "timeOfDay": "DAY",
      "timeMarker": "Christmas Eve",
      "timelineShift": false,
      "timelineNote": ""
    }
  ],
  "settingClues": [
    {"category": "CUSTOM", "description": "Christmas Eve observed as a holiday",
     "quote": "on Christmas Eve", "chapter": 1}
  ]
}
```

### 4. World synthesis

Runs once per book, over every setting clue and location name the scene pass collected. Locations come back because scene chunks run in parallel and name one place differently (the call groups the names), and because each place gets one visual description the comic script and the World page use. The answer refers to names by id and never repeats them. Output schema: `WorldSynthesis` → `SynthesizedLocation`. Its `promptLine` is the `{setting}` value reused in later image prompts.

**System prompt**

```text
You describe the world of a novel for an illustration pipeline, from evidence extracted from the whole book: setting clues with quotes, and the locations its scenes use.

- Base every field on the clues. You may use general knowledge to turn a period and region into typical clothing, architecture and light, but never contradict a clue.
- realism: REALISTIC unless the clues show magic, the supernatural or speculative technology. MIXED when the story moves between our world and another.
- period: as concrete as the evidence allows (decade or century, era name). periodSource is CITED only when a clue states the period or a datable event; otherwise INFERRED.
- clothingNorms: typical dress by class, gender and age in this world.
- promptLine: at most 40 words an image prompt can use as-is: period, place, typical dress and architecture. No character names, no plot, no art style.
- locations: one entry per real place, referred to by id. Put every given id in exactly one entry's ids, the id with the clearest name first; merge locations whose names clearly mean the same place ("Netherfield", "Netherfield Park"). Add no new places and never repeat the names. visualDescription combines the given descriptions with what is typical for the setting.
```

**User message template**

```text
Title: {title or "unknown"}
Author: {author or "unknown"}

Setting clues:
{- [CATEGORY] description | quote: exact quote}

Locations:
{- id={n} | name: location name | descriptions: description; description}
```

**Example user message**

```text
Title: A Christmas Carol
Author: Charles Dickens

Setting clues:
- [REGION] London streets and the City | quote: the city clocks had only just gone three
- [TECHNOLOGY] candles and coal fires for light and heat | quote: candles were flaring in the windows of the neighbouring offices
- [MAGIC] ghosts and spirits visit the living | quote: I am the Ghost of Christmas Past.

Locations:
- id=0 | name: Scrooge's counting-house | descriptions: a cold office with a small back room for the clerk
- id=1 | name: Scrooge's bedroom
- id=2 | name: Scrooge's chambers
```

**Example output (abridged)**

```json
{
  "realism": "SUPERNATURAL",
  "genre": "Victorian ghost story",
  "period": "1840s, early Victorian era",
  "periodSource": "INFERRED",
  "region": "London, England",
  "technology": "candlelight, coal fires, horse-drawn carriages",
  "clothingNorms": "men in frock coats, waistcoats and top hats; women in long dresses and shawls; the poor in patched wool",
  "architecture": "narrow brick and stone buildings, dark panelled offices, cramped terraced houses",
  "visualMood": "foggy, cold, dim candlelight with warm firelit interiors",
  "promptLine": "Early Victorian London in the 1840s: foggy cobbled streets, brick and stone buildings, candlelit panelled rooms; men in frock coats and top hats, women in long dresses and shawls.",
  "locations": [
    {"ids": [0],
     "visualDescription": "a cold, dim Victorian office with a tall desk, ledgers and a tiny coal fire; a small cell-like back room for the clerk"},
    {"ids": [2, 1],
     "visualDescription": "gloomy rooms in an old building with a four-poster bed, a small fireplace and heavy curtains"}
  ]
}
```

## Character portraits

Claude writes an 80-word visual description from the extracted observations; Gemini then draws a full-body reference image from it. Every image prompt in this doc includes `{style}`, the `prompt` column of the `image_style` table. The default row (migration `V5__character_portraits.sql`) is:

```text
Graphic novel comic page in a whimsical middle-grade/YA indie comic style, clean hand-inked linework with slight line-weight variation, fine hatching for fur and fabric texture, stippled dotted foliage, soft flat digital coloring with simple cel shading and subtle gradients, muted earthy palette of sage green, dusty mauve, mustard ochre, terracotta and pale mint, warm ambient light, matte printed paper texture. Characters with large round wide-set eyes with tiny dot pupils.
```

In examples below this text is shortened to `Graphic novel comic page in a whimsical middle-grade/YA indie comic style, …`.

### 5. Portrait description

Output schema: `PortraitDescription` (`visualDescription`, `inventedTraits`). A blank `visualDescription` is rejected in code.

**System prompt**

```text
You describe one character of a novel for an image model that draws a character reference image. You get the character's sex, the observations the book makes about their appearance, clothing and role, and the book's setting.

- Use every observation not marked (later) and never contradict one.
- Unusual beings stay unusual. When realism is SUPERNATURAL, FANTASY, SCIENCE_FICTION or MIXED, or the observations show a being that is not an ordinary human (a ghost, spirit, creature, machine), keep every unusual feature: light it gives off, odd proportions or size, an age that does not match the face, translucency, extra or missing limbs, objects it holds. Never turn it into an ordinary person of the period. When the sex is UNDEFINED for such a being, do not pick one.
- A body part the observations call bare stays bare: never give bare feet shoes or sandals, bare legs stockings or trousers, or a bare head a hat. A garment observed as taken off or absent is not worn.
- An observation marked (later) is stated only later in the story and is not true yet at the point drawn. Take from it only lasting traits: hair, eyes, skin, build, height, age, permanent scars or tattoos. Ignore it when it is a temporary state, such as an injury, bruise, swelling, blood, dirt, or wet, stained or torn clothes. Later clothing is only a hint of the character's usual style.
- Dress the character in one coherent outfit. Never layer garments that replace each other, such as shorts over trousers or two pairs of shoes; when clothing observations conflict, a current one wins over a later one, otherwise keep one of them.
- Fill in missing details (age, build, hair, clothing pieces, colours) so they fit the stated nature of the being first, then the sex, role, period, region and clothing norms. Never fill in a detail that contradicts an observation or makes an unusual being ordinary; leave it out instead. List every filled-in detail in inventedTraits.
- When there are no appearance observations, assume an appearance typical of the occupation, social class and clothing (apparent age, build, grooming, hairstyle) and list it in inventedTraits.
- visualDescription is never empty, even when every observation list is empty.
- visualDescription: at most 80 words of English, concrete and visual: apparent age, build, face, hair, eyes, skin, then clothing from head to feet with colours and materials. For an unusual being, name its unusual features first.
- Never write a name of any person, the book's title or author, or a real person. No plot, art style, background or pose.
```

**User message template**

```text
Sex: {MALE|FEMALE|UNDEFINED}

Appearance:
{- [CATEGORY] description (implied) (later) — or "(none yet)"}

Clothing:
{- [CATEGORY] description ...}

Role:
{- [CATEGORY] description ...}

Setting:
realism: {REALISTIC|FANTASY|SCIENCE_FICTION|SUPERNATURAL|MIXED}
period: {period or "unknown"}
region: {region or "unknown"}
clothing norms: {clothingNorms or "unknown"}
summary: {promptLine or "unknown"}
```

`(implied)` marks an inferred observation; `(later)` marks one first stated after the point being drawn.

**Example user message**

```text
Sex: MALE

Appearance:
- [AGE] old man (implied)
- [FACE] pointed nose, shrivelled cheek, thin blue lips
- [HAIR] frosty white hair and eyebrows, wiry chin

Clothing:
- [HEADWEAR] nightcap (later)
- [OUTERWEAR] dressing-gown (later)

Role:
- [OCCUPATION] counting-house owner, moneylender
- [SOCIAL_CLASS] wealthy businessman (implied)

Setting:
realism: SUPERNATURAL
period: 1840s, early Victorian era
region: London, England
clothing norms: men in frock coats, waistcoats and top hats; women in long dresses and shawls
summary: Early Victorian London in the 1840s: foggy cobbled streets, brick and stone buildings, candlelit panelled rooms; men in frock coats and top hats, women in long dresses and shawls.
```

**Example output**

```json
{
  "visualDescription": "Elderly man, about seventy, thin and slightly stooped. Gaunt face with a sharp pointed nose, sunken cheeks, thin bluish lips and a stubbly white chin; frosty white hair and bushy white eyebrows; pale grey eyes; pallid skin. Black silk top hat, high white collar with a black cravat, dark grey waistcoat, long black wool frock coat, charcoal trousers, worn black leather shoes.",
  "inventedTraits": ["about seventy", "pale grey eyes", "black silk top hat", "black cravat", "dark grey waistcoat", "long black wool frock coat", "charcoal trousers", "worn black leather shoes"]
}
```

### 6. Portrait image — base

`PortraitPrompts.base(style, description)`, text only, sent to `GeminiImageClient.generate`.

**Template**

```text
A single character reference image, not a comic page: exactly one person, full body from head to feet, front three-quarter view, neutral standing pose, plain off-white background. No scenery, no props, no panels, no borders, no speech bubbles, no text.

Art style: {style}
Colours named in the character description take priority over the style's palette.

Character: {visualDescription}
```

**Example**

```text
A single character reference image, not a comic page: exactly one person, full body from head to feet, front three-quarter view, neutral standing pose, plain off-white background. No scenery, no props, no panels, no borders, no speech bubbles, no text.

Art style: Graphic novel comic page in a whimsical middle-grade/YA indie comic style, …
Colours named in the character description take priority over the style's palette.

Character: Elderly man, about seventy, thin and slightly stooped. Gaunt face with a sharp pointed nose, sunken cheeks, thin bluish lips and a stubbly white chin; frosty white hair and bushy white eyebrows; pale grey eyes; pallid skin. Black silk top hat, high white collar with a black cravat, dark grey waistcoat, long black wool frock coat, charcoal trousers, worn black leather shoes.
```

### 7. Portrait image — later look

`PortraitPrompts.look(style, description)`, sent with the base portrait as the image to edit. Used when the character's look changes later in the book.

**Template**

```text
Edit this character reference image to show the same person later in the story. Keep the face, hair, body proportions and art style unless the description changes them; change the clothing and appearance to match the description.

A single character reference image, not a comic page: exactly one person, full body from head to feet, front three-quarter view, neutral standing pose, plain off-white background. No scenery, no props, no panels, no borders, no speech bubbles, no text.

Art style: {style}
Colours named in the character description take priority over the style's palette.

Character: {visualDescription of the later look}
```

**Example (the tail that differs)**

```text
Edit this character reference image to show the same person later in the story. Keep the face, hair, body proportions and art style unless the description changes them; change the clothing and appearance to match the description.

[framing + style as in #6]

Character: Elderly man, about seventy, thin and slightly stooped, same gaunt face and white hair. White cotton nightcap with a tassel, long faded maroon dressing-gown tied at the waist over a white nightshirt, bare ankles, worn brown slippers.
```

### 8. Portrait image — user edit

`PortraitPrompts.edit(style, change)`, sent with the current portrait. `{change}` is the reader's own text from the portrait edit form.

**Template**

```text
Edit this character reference image. Keep the same person, pose, framing, background and art style; change only this: {user change}

Art style: {style}
```

**Example**

```text
Edit this character reference image. Keep the same person, pose, framing, background and art style; change only this: make the frock coat dark green and add round wire spectacles

Art style: Graphic novel comic page in a whimsical middle-grade/YA indie comic style, …
```

## Comic script (Claude)

A comic starts from the reader's request: Claude first picks the scene, then writes the panel-by-panel script that every later image prompt is built from.

### 9. Scene selection

Output schema: `SceneSelection` (`matched`, `sceneIndex`, `reason`, `alternatives`).

**System prompt**

```text
You pick the scene of a novel that a reader's request means. You get the request and the book's scenes in reading order, one per line: number, location, time of day, the characters present (a * marks those who speak) and a summary.

- Choose the one scene that best matches the request. Use the reading order for requests about order, such as "first meeting", "the last time" or "after the ball".
- When the request is about a conversation, prefer a scene where those characters speak.
- matched is false only when no scene fits at all; then sceneIndex is 0.
- List up to 2 other scenes that could also be meant in alternatives, best first; never repeat the chosen scene.
- Write reasons in English.
```

**User message template**

```text
Request: {reader's request}

Scenes:
#{sceneIndex} | {location or "unknown place"} | {timeOfDay} | {Name*, Name — or "nobody named"} | {summary}
```

**Example user message**

```text
Request: when the first ghost visits Scrooge

Scenes:
#1 | Scrooge's counting-house | DAY | Ebenezer Scrooge*, Bob Cratchit*, Fred* | On Christmas Eve Scrooge works in his cold counting-house and refuses his nephew's invitation.
#2 | Scrooge's chambers | NIGHT | Ebenezer Scrooge*, Jacob Marley* | Marley's ghost visits Scrooge in chains and warns him of three spirits.
#3 | Scrooge's chambers | NIGHT | Ebenezer Scrooge*, Ghost of Christmas Past* | Scrooge wakes at one o'clock and meets a childlike spirit with a glowing head.
#4 | country road near Scrooge's school | DAY | Ebenezer Scrooge*, Ghost of Christmas Past* | The spirit takes Scrooge to the town of his boyhood.
```

**Example output**

```json
{
  "matched": true,
  "sceneIndex": 3,
  "reason": "Scene 3 is where the Ghost of Christmas Past, the first of the three spirits, appears to Scrooge.",
  "alternatives": [
    {"sceneIndex": 2, "reason": "Marley's ghost is the first ghost to visit Scrooge, though not one of the three spirits."}
  ]
}
```

### 10. Comic script

Runs on `claude-sonnet-5-5` with server-side refusal fallback, because novels often contain violence or romance. Output schema: `ComicScript` → `Location`, `Panel` (`Figure`, `Line`), `CastLook`. Code rejects 0 or more than 3 locations, a blank location description, a wrong panel count and an out-of-range location index.

**System prompt**

```text
You adapt one scene of a novel into a short comic. You get the scene text between <scene> tags, a little text before and after it for context only, the location, the time of day, the book's setting, the cast with the looks of their reference images, and possibly the reader's request and the number of panels.

Panels
- Write exactly the requested number of panels. Without a number, choose 2 to 10 to fit the scene, about one panel per key moment.
- When the request names a part of the scene, adapt only that part. Never adapt the context text. The scene text may contain a chapter heading; ignore it.
- First choose what the comic tells: one exchange or one short run of events, with a beginning and an end, that fits the number of panels. When the scene is longer than the panels can carry, adapt that stretch instead of picking lines from all over the scene. Use a second exchange only when both stay complete.
- The page shows only pictures and dialog. Write for a reader who has never read the book.
- The dialog reads as a conversation in the scene's order: every line follows from the line before it. Keep a question with its answer, a reply with the line it responds to, and the line or picture that shows what "it", "she" or "there" means. Drop whole exchanges, never the middle of one.
- Lines from distant parts of the scene must not read as if one answered the other: finish the first exchange, and let the next panel's picture show that something new begins.
- Let the last line close the exchange or be the scene's own turning point, never a question the scene goes on to answer.
- To shorten a long speech, quote only its most important whole sentence.
- quote holds only the words the character says aloud, taken from the scene text in the book's language. Never reword, translate, summarize or invent the spoken words.
- Leave out all narration from quote: speech tags such as "he said" or "Scrooge demanded", and actions or descriptions, whether they come before, between or after the spoken words. Leave out the quotation marks that open and close the speech.
- When narration interrupts one speech, join its spoken parts into one line and keep their punctuation: from "The hour itself," said Scrooge triumphantly, "and nothing else!" the quote is: The hour itself, and nothing else! Never split one speech into two lines.
- Keep quotation marks that belong to the speech itself, such as a character quoting someone else.
- At most 2 dialog lines per panel. speaker is the cast name of who says the line; when the text does not say, infer it from the turn order.
- Vary the camera: open with an ESTABLISHING or WIDE shot, use CLOSE_UP for emotional beats and OVER_THE_SHOULDER for exchanges. Choose WIDE or LANDSCAPE aspect for establishing and group shots, PORTRAIT or SQUARE for close-ups.
- characters: the named cast members visible in the panel, at most 3, by their cast names. A speaker is usually visible. pose: their action, pose, expression and gaze. looks stays empty for the cast and the other characters; for anyone else named in the text, describe their apparent age, build, hair and clothing from the text or plausibly for the setting, identically in every panel.
- composition: concrete and visual: who stands where, what they do, camera angle, light. Refer to the visible characters only as [A], [B] and [C], in the order of characters. Describe only what is seen. Never describe how [A], [B] or [C] look or what they wear: their looks come from reference images.
- Describe a prop by its shape, size and material, not by a rare or period name: "a tall cone-shaped metal candle snuffer", not "an extinguisher cap".
- extras: unnamed people in the panel, such as servants or a crowd; empty when there are none.
- sourceQuote: one sentence of the scene text that the panel shows, copied character for character.
- location: the index in locations of the place the panel shows. When a character goes to another place, those panels use that place; when they come back, use the first place's index again.
- cameraFacing: the side of the place the camera looks at. The establishing view faces BACK; a reverse shot, such as someone seen in the doorway the establishing camera stands by, faces FRONT; LEFT and RIGHT are the side walls. Keep one place seen from few sides: reuse the side of an earlier panel when the story allows it.

Narration and delivery
The comic is also read aloud: a narrator speaks a panel's narration before its dialog lines.
- narration: the narrator's words that lead into the panel, a short passage of the scene's narration that introduces what the panel shows, copied from the scene text in the book's language, at most 30 words. Never dialog, never reworded or invented. Required for a panel without dialog; otherwise only when the dialog alone does not explain the panel. Leave out speech tags.
- delivery: how the character says the line, as 1-2 short English audio directions separated by commas, such as whispers, shouts, angrily, sadly, sarcastically, laughs, sighs, frightened, taken from the scene text and its mood. Empty when the line is said plainly.

Continuity
- cast: one entry for every cast member visible in any panel, the same for the whole scene.
- outfit: what they wear in this scene. Follow the scene text, then common sense for the situation even when it contradicts the reference looks: in bed or just risen means nightclothes, at home means no hat or outdoor coat, bare feet stay bare. Invent plausible clothes for the period when the text does not say.
- features: the distinctive visible features the scene text states, such as a light shining from the head, a child's size, bare feet or long white hair. When bodyDiffers, describe the whole look: apparent age, build, face, hair and skin.
- props: what they carry, by shape, size and material.
- differsFromReference: true when outfit, features or props differ from the reference looks or the cast gives no looks. bodyDiffers: true when the scene gives them another body, age or proportions than the reference looks, such as a child where the reference shows an adult.

Locations
- locations: every place a panel shows, at most 3, the scene's location first. A place the characters leave and come back to is one entry.
- description: the place with nobody in it: architecture, furniture, objects, light for the time of day, weather.
- roomLayout: up to 8 fixed objects of the place and where they are, seen from its establishing view: "window: left wall", "four-poster bed: back wall, centre", "fireplace: right wall". Use back wall, left wall, right wall and front wall (behind the establishing camera); outdoors the same names stand for ahead, left, right and behind. When a panel faces the front wall, name what stands there, such as the door. Every panel keeps every object where the layout puts it.

Write every field except quote, sourceQuote and narration in English. Never write a name of a person, the book's title or a real person in composition, pose, extras, locations, outfit, features or props.
```

**User message template**

```text
Panels: {panel count or "choose 2-10"}
Request: {reader's request or "none"}
Location: {location or "unknown"}{ - locationDescription, when present}
Time of day: {DAWN|DAY|EVENING|NIGHT|UNKNOWN}
Setting: {world promptLine or "unknown"}

Cast:
{- Name (also: alias), SEX[, speaks][; reference looks: portrait description]}

Other characters of the book:
{- Name (also: alias) — or "(none yet)"}

<context_before>
{text just before the scene}
</context_before>
<scene>
{scene text}
</scene>
<context_after>
{text just after the scene}
</context_after>
```

**Example user message**

```text
Panels: 3
Request: when the first ghost visits Scrooge
Location: Scrooge's chambers - gloomy rooms in an old building with a four-poster bed, a small fireplace and heavy curtains
Time of day: NIGHT
Setting: Early Victorian London in the 1840s: foggy cobbled streets, brick and stone buildings, candlelit panelled rooms; men in frock coats and top hats, women in long dresses and shawls.

Cast:
- Ebenezer Scrooge (also: Scrooge), MALE, speaks; reference looks: Elderly man, about seventy, thin and slightly stooped. [...] long black wool frock coat, charcoal trousers, worn black leather shoes.
- Ghost of Christmas Past (also: the Spirit), UNDEFINED, speaks; reference looks: A small childlike spirit with the bearing of an old man, a bright clear jet of light rising from the crown of its head. [...]

Other characters of the book:
- Jacob Marley (also: Marley)
- Bob Cratchit (also: the clerk)

<context_before>
The quarter was so long, that he was more than once convinced he must have sunk into a doze unconsciously [...]
</context_before>
<scene>
Light flashed up in the room upon the instant, and the curtains of his bed were drawn. [...] Scrooge, starting up into a half-recumbent attitude, found himself face to face with the unearthly visitor who drew them [...]
"Are you the Spirit, sir, whose coming was foretold to me?" asked Scrooge.
"I am!"
The voice was soft and gentle. [...]
"Who, and what are you?" Scrooge demanded.
"I am the Ghost of Christmas Past."
"Long Past?" inquired Scrooge: observant of its dwarfish stature.
"No. Your past."
</scene>
<context_after>
Perhaps, Scrooge could not have told anybody why, if anybody could have asked him [...]
</context_after>
```

**Example output (abridged to one location and two panels)**

```json
{
  "locations": [
    {
      "name": "bedroom",
      "description": "A gloomy old bedroom at night: dark panelled walls, a heavy four-poster bed with dark curtains, a small dying coal fire, bare floorboards, a sudden bright white light filling the room.",
      "roomLayout": ["four-poster bed: back wall, centre", "fireplace: right wall", "window with heavy curtains: left wall", "door: front wall"]
    }
  ],
  "panels": [
    {
      "shot": "WIDE",
      "aspect": "LANDSCAPE",
      "location": 0,
      "characters": [
        {"name": "Ebenezer Scrooge", "pose": "half sitting up in bed, propped on one elbow, eyes wide, mouth open in shock", "looks": ""},
        {"name": "Ghost of Christmas Past", "pose": "standing at the bedside holding the bed curtain open, calm gaze on [A]", "looks": ""}
      ],
      "composition": "[A] sits up in the four-poster bed at the centre; [B] stands at the left of the bed holding the curtain aside; white light from [B]'s head floods the dark room. Eye-level camera from the foot of the bed.",
      "extras": "",
      "dialog": [],
      "sourceQuote": "Light flashed up in the room upon the instant, and the curtains of his bed were drawn.",
      "cameraFacing": "BACK",
      "narration": "Light flashed up in the room upon the instant, and the curtains of his bed were drawn."
    },
    {
      "shot": "OVER_THE_SHOULDER",
      "aspect": "SQUARE",
      "location": 0,
      "characters": [
        {"name": "Ebenezer Scrooge", "pose": "seen from behind, leaning forward, peering down suspiciously", "looks": ""},
        {"name": "Ghost of Christmas Past", "pose": "looking up at [A] with a gentle, serious expression", "looks": ""}
      ],
      "composition": "Over [A]'s shoulder toward [B], who stands small beside the bed, lit by the glow from its own head.",
      "extras": "",
      "dialog": [
        {"speaker": "Ebenezer Scrooge", "quote": "Long Past?", "delivery": "suspiciously"},
        {"speaker": "Ghost of Christmas Past", "quote": "No. Your past.", "delivery": "softly"}
      ],
      "sourceQuote": "\"Long Past?\" inquired Scrooge: observant of its dwarfish stature.",
      "cameraFacing": "LEFT",
      "narration": ""
    }
  ],
  "cast": [
    {"name": "Ebenezer Scrooge", "outfit": "white cotton nightcap, long white nightshirt", "features": "", "props": "",
     "differsFromReference": true, "bodyDiffers": false},
    {"name": "Ghost of Christmas Past", "outfit": "pure white tunic with a shining belt", "features": "child-sized body, long white hair, a jet of bright light from the crown of the head",
     "props": "a branch of green holly", "differsFromReference": false, "bodyDiffers": false}
  ]
}
```

## Script review loop (Claude)

Runs right after the comic script (#10), before anything is drawn (`ScriptReviewLoop`). A script whose dialog has BREAK issues is written again (#22) and reviewed again, up to `highlight.comic.script-review.max-repairs` times (2). The script with the fewest breaks is kept; a repair that does not lower them, or a call that fails, ends the loop. A redrawn comic copies its script and is not reviewed.

### 21. Script review

Output schema: `ScriptReview` → `Issue` (`panel`, `severity`, `problem`, `fix`).

**System prompt**

```text
You check that the dialog of a short comic, adapted from one scene of a novel, reads as a conversation. You get the comic panel by panel between <comic> tags, the scene text between <scene> tags, the reader's request and the number of panels.

Read the comic first, as someone who has never read the book and sees only its pictures and dialog. Then use the scene to see what the comic left out. Lines in (parentheses) are notes of a program about where a dialog line stands in the scene: use them as hints, they can be wrong for short or shortened lines.

Report an issue for:
- a question left without its answer, although the scene answers it and the comic goes on to another topic;
- a reply or reaction without the line it responds to;
- two lines from distant parts of the scene that read as if one answered the other;
- "it", "she", "there" or a similar word whose meaning neither the dialog nor a picture shows;
- a line by the wrong speaker, out of the scene's order, or with words the scene does not have;
- narration, such as "he said", inside a line.

- severity: BREAK when the reader cannot follow the conversation or takes it the wrong way; MINOR otherwise.
- fix: the smallest change that helps: which lines to drop, replace or add, quoting the scene's lines exactly. Keep to the number of panels and at most 2 lines per panel, so adding a line usually means dropping another. When two exchanges do not fit, keep the one the request asks for, or else the more dramatic one.
- Leaving out parts of the scene is no issue when the rest reads well. Do not judge the choice of moments, the pictures, the camera or the style.
- Return an empty list when the dialog reads well.
```

**User message template** — the transcript comes from `ScriptTranscript`, with labels replaced by names. Narration is left out, because it is read aloud and not drawn. The notes in parentheses come from code that looks the lines up in the scene.

```text
Request: {reader's request — or "none"}
Panels: {number — or "chosen by the script, 2-10"}

<comic>
Panel 1
Picture: {composition} {Name: pose.} {Also: extras}
{Name}: {line}
{(not found in the scene) | (comes earlier in the scene than the line before it) | (N characters of the scene lie between this line and the one before it)}
...
</comic>
<scene>
{scene text}
</scene>
```

**Example output**

```json
{
  "issues": [
    {"panel": 2, "severity": "BREAK", "problem": "Scrooge's answer has no question before it.",
     "fix": "Replace the first line of panel 1 with: Who, and what are you?"}
  ]
}
```

### 22. Script repair

The system prompt, schema, model, effort and validation of #10. The user message is #10's, followed by:

```text
This script was written for the scene, but its dialog does not read well:
<previous_script>
{the script as JSON}
</previous_script>
<problems>
{- Panel n (SEVERITY): problem Fix: fix}
</problems>
Write the whole script again with every problem fixed. Keep the number of panels, and keep the panels, locations and looks the problems do not concern as they are. When a panel's dialog changes, change its picture, characters, sourceQuote, narration and delivery to match.
```

## Comic images (Gemini)

`ComicPrompts` turns the script into image prompts for `gemini-3-pro-image`. Three rules apply:

- Every prompt forbids text, because speech bubbles are drawn later in code. Backgrounds, panels and repairs also ask for one full-bleed illustration, at the start and again at the end; scene looks (#11, #12) use the character framing instead.
- `{style}` is cleaned first: "comic page", "manga strip" and similar become "comic illustration", and "page layout" becomes "composition". The default style therefore starts `Graphic novel comic illustration in a whimsical …`.
- The script's visual fields carry no names. People are "person A", "person B", tied to reference images by number, and `ComicPrompts.withoutNames` replaces any name the script leaked with "someone". Not filtered: the scene's location name ("Also described as" in #13, which can hold a name, as its example shows), the world prompt line and the reader's change requests.

Shared fragments used below:

| Fragment | Text |
| --- | --- |
| `FULL_BLEED` | One full-bleed illustration: the artwork runs to all four edges of the image, with no border, margin, frame line or band. |
| `NO_TEXT` | No text, letters, speech bubbles, captions, sound effects or signatures. |
| `LOOK_FRAMING` | A single character reference image, not a comic page: exactly one person, full body from head to feet, front three-quarter view, neutral standing pose, holding the props named below, plain off-white background. No scenery, no other people, no text. |
| `{sceneLook}` | `Outfit: {outfit}. Features: {features}. Carries: {props}.` — blank parts left out |

### 11. Scene look — costume edit

`ComicPrompts.costume(style, sceneLook)`, sent with the character's portrait as the image to edit. Used when the script's `CastLook.differsFromReference` is true and `bodyDiffers` is false.

**Template**

```text
Edit this character reference image to show the same person as they look in one scene of the story. Keep the face, hair, body proportions and art style; change the clothing and add the features and props to match the description.

{LOOK_FRAMING}

Art style: {cleaned style}

In this scene: {sceneLook}
```

**Example**

```text
Edit this character reference image to show the same person as they look in one scene of the story. Keep the face, hair, body proportions and art style; change the clothing and add the features and props to match the description.

A single character reference image, not a comic page: exactly one person, full body from head to feet, front three-quarter view, neutral standing pose, holding the props named below, plain off-white background. No scenery, no other people, no text.

Art style: Graphic novel comic illustration in a whimsical middle-grade/YA indie comic style, …

In this scene: Outfit: white cotton nightcap, long white nightshirt.
```

### 12. Scene look — from text

`ComicPrompts.lookFromText(style, sceneLook)`, text only. Used when `bodyDiffers` is true, because editing the portrait would keep the wrong body.

**Template**

```text
{LOOK_FRAMING}

Art style: {cleaned style}

Character: {sceneLook}
```

**Example**

```text
A single character reference image, not a comic page: exactly one person, full body from head to feet, front three-quarter view, neutral standing pose, holding the props named below, plain off-white background. No scenery, no other people, no text.

Art style: Graphic novel comic illustration in a whimsical middle-grade/YA indie comic style, …

Character: Outfit: a schoolboy's short grey jacket, white shirt, knee breeches, grey stockings, black shoes. Features: a boy of about ten, thin, pale, with short dark hair. Carries: a small worn book.
```

### 13. Background plate

`ComicPrompts.background(...)`, text only, drawn 16:9. The primary plate of each script location, facing the back wall.

**Template**

```text
{FULL_BLEED}
Draw the empty location of a comic scene: a background plate with no people, animals or figures in it, wide view at eye level. {NO_TEXT}

Location: {location description}
Also described as: {location name}            ← when present
Room layout: {item; item}. The view faces the {facing} and shows as many of these as it can, each on its wall.
                                              ← or "The view faces the {facing}." without a layout
Time of day: {dawn|day|evening|night}         ← when known

Setting: {world promptLine}                   ← when known
Art style: {cleaned style}
{FULL_BLEED}
```

**Example**

```text
One full-bleed illustration: the artwork runs to all four edges of the image, with no border, margin, frame line or band.
Draw the empty location of a comic scene: a background plate with no people, animals or figures in it, wide view at eye level. No text, letters, speech bubbles, captions, sound effects or signatures.

Location: A gloomy old bedroom at night: dark panelled walls, a heavy four-poster bed with dark curtains, a small dying coal fire, bare floorboards, a sudden bright white light filling the room.
Also described as: Scrooge's chambers
Room layout: four-poster bed: back wall, centre; fireplace: right wall; window with heavy curtains: left wall; door: front wall. The view faces the back wall and shows as many of these as it can, each on its wall.
Time of day: night

Setting: Early Victorian London in the 1840s: foggy cobbled streets, brick and stone buildings, candlelit panelled rooms; men in frock coats and top hats, women in long dresses and shawls.
Art style: Graphic novel comic illustration in a whimsical middle-grade/YA indie comic style, …
One full-bleed illustration: the artwork runs to all four edges of the image, with no border, margin, frame line or band.
```

### 14. Turned background

`ComicPrompts.turnedBackground(...)`, sent with the primary plate as image 1. Draws another side of the same room for panels whose camera faces it.

**Template** (inserted after the opening of #13, before `Location:`)

```text
Image 1 shows this location, empty, facing its {primary facing}. Draw the same room with the camera turned to face its {facing}: keep the architecture, materials, furniture style, light and colour palette of image 1, but show the {facing}, which image 1 does not show. Do not copy the view of image 1.
```

**Example**

```text
[FULL_BLEED + opening as in #13]

Image 1 shows this location, empty, facing its back wall. Draw the same room with the camera turned to face its left wall: keep the architecture, materials, furniture style, light and colour palette of image 1, but show the left wall, which image 1 does not show. Do not copy the view of image 1.

Location: A gloomy old bedroom at night: [...]
Room layout: [...]. The view faces the left wall and shows as many of these as it can, each on its wall.
[...]
```

### 15. Panel

`ComicPrompts.panel(style, input)`, sent with numbered reference images (background, an earlier panel of the same view, then each person's scene look or portrait) in the panel's aspect ratio.

**Template**

```text
{FULL_BLEED}
Draw one frame of a comic scene, not a page or a strip. {NO_TEXT}

Image {n} shows the location of the scene, empty, facing its {facing}: keep its architecture, furniture, light and colour palette.
Image {n} is an earlier panel of this scene seen from the same side: keep the same room, light and looks of the people.
Room layout: {item; item}.
Camera faces: {facing}. Keep every object where the room layout puts it; draw only what this view shows.
{one figure line per person — see below}

Shot: {shot description}
Panel: {composition, with [A] → person A}
Poses:
- Person A: {pose}
Other people, drawn as anonymous extras: {extras}    ← or "No other people."
Change requested: {reader's regenerate instruction}   ← when present

Setting: {world promptLine}
Art style: {cleaned style}
{FULL_BLEED}
```

Figure line variants:

| Reference available | Line |
| --- | --- |
| Scene look image | Image {n} shows person {X} as they look in this scene: draw exactly this person, with the same face, hair, build, clothing and props, in the pose below, not the reference pose. Person {X}: {sceneLook} |
| Portrait + scene look text | Image {n} is the reference of person {X}: draw exactly this person, with the same face, hair and build, in the pose below, not the reference pose. In this scene person {X} looks like this instead of the reference's clothing: {sceneLook} |
| Portrait only | Image {n} is the reference of person {X}: draw exactly this person, with the same face, hair, build and clothing, in the pose below, not the reference pose. Person {X}: {portrait description} |
| No image | Person {X} has no reference image. Person {X}: {description} In this scene: {sceneLook} |

Shot descriptions: ESTABLISHING "establishing shot: the whole location, figures small" · WIDE "wide shot: full figures and their surroundings" · MEDIUM "medium shot: figures from the waist up" · CLOSE\_UP "close-up: head and shoulders" · OVER\_THE\_SHOULDER "over-the-shoulder shot: one figure seen past another's shoulder".

**Example** (panel 1 of the script example: image 1 = bedroom plate, image 2 = the nightclothes scene look, image 3 = the spirit's portrait)

```text
One full-bleed illustration: the artwork runs to all four edges of the image, with no border, margin, frame line or band.
Draw one frame of a comic scene, not a page or a strip. No text, letters, speech bubbles, captions, sound effects or signatures.

Image 1 shows the location of the scene, empty, facing its back wall: keep its architecture, furniture, light and colour palette.
Room layout: four-poster bed: back wall, centre; fireplace: right wall; window with heavy curtains: left wall; door: front wall.
Camera faces: back wall. Keep every object where the room layout puts it; draw only what this view shows.
Image 2 shows person A as they look in this scene: draw exactly this person, with the same face, hair, build, clothing and props, in the pose below, not the reference pose. Person A: Outfit: white cotton nightcap, long white nightshirt.
Image 3 is the reference of person B: draw exactly this person, with the same face, hair, build and clothing, in the pose below, not the reference pose. Person B: A small childlike spirit with the bearing of an old man, a bright clear jet of light rising from the crown of its head [...]

Shot: wide shot: full figures and their surroundings
Panel: person A sits up in the four-poster bed at the centre; person B stands at the left of the bed holding the curtain aside; white light from person B's head floods the dark room. Eye-level camera from the foot of the bed.
Poses:
- Person A: half sitting up in bed, propped on one elbow, eyes wide, mouth open in shock
- Person B: standing at the bedside holding the bed curtain open, calm gaze on person A
No other people.

Setting: Early Victorian London in the 1840s: foggy cobbled streets, brick and stone buildings, candlelit panelled rooms; men in frock coats and top hats, women in long dresses and shawls.
Art style: Graphic novel comic illustration in a whimsical middle-grade/YA indie comic style, …
One full-bleed illustration: the artwork runs to all four edges of the image, with no border, margin, frame line or band.
```

## Panel review loop (Claude + Gemini)

Each drawn panel is checked by Claude with vision. A panel with no critical failure and a score of at least 80 is kept. Otherwise it is repaired by an image edit (#17) when the review names one fix, or redrawn with the faults listed (#18), up to 3 image calls per panel (`highlight.comic.review` in `application.yml`). The best-scored drawing is kept.

### 16. Panel review

Runs on `claude-sonnet-5-5` with refusal fallback. Output schema: `PanelReview` → `Check` (`id`, `pass`, `severity`, `note`), `score`, `repair`.

**System prompt**

```text
You review one drawn comic panel. Image 1 is the panel; the other images are the references it was drawn from, as their captions say. You get a checklist of what the panel must show.

- Answer every checklist item, in order, with its id. pass is true when the panel shows it; judge only what is visible and ignore small differences in colour, line or style.
- severity of a failed item: CRITICAL for a wrong, missing or extra person, clothing that contradicts the look, any text or letters, a border, frame or plain band, or a malformed face, hand or body; MAJOR for a missing prop or feature, an object on the wrong wall, or a wrong action or pose; MINOR for anything else. A passed item is MINOR.
- note: what is wrong, in a few words.
- score: how well the panel matches the whole checklist, 0 to 100.
- repair: when the most important failure can be fixed by editing the image (clothing, a prop, a feature, removing text, a frame, an object or an extra person), one instruction for that edit, naming what to change and into what, without image numbers. Empty when nothing failed or the panel must be drawn again: wrong people, wrong action or composition, or several critical failures.
```

**User message template** — each image follows its caption, then the checklist from `ComicPrompts.checklist`:

```text
Image 1: the panel to review.
[panel image]
Image {n+1}: {the empty location of the scene, facing its {facing} | an earlier panel of this scene, seen from the same side | person {X} as they look in this scene | the reference portrait of person {X}}.
[reference image]
...
Checklist:
- people: Exactly these people, each once: person A, person B[; besides them only anonymous extras: {extras}].
- person-{X}: Person {X} looks like image {n}: the same face, hair, build, clothing and props. {sceneLook}
- action: The panel shows: {composition} Person A: {pose}. Person B: {pose}.
- room: The camera faces the {facing}; every fixed object is where the room layout puts it: {roomLayout}.
- text: No text, letters, speech bubbles, captions, sound effects or signatures.
- frame: No border, frame line, margin or plain band: the artwork reaches all four edges.
- anatomy: No malformed faces, hands or bodies, and no person drawn twice.
```

The review's image numbers are the drawing's numbers + 1, because the panel itself is image 1.

**Example user message** (for the panel in #15)

```text
Image 1: the panel to review.
[panel]
Image 2: the empty location of the scene, facing its back wall.
[bedroom plate]
Image 3: person A as they look in this scene.
[nightclothes look]
Image 4: the reference portrait of person B.
[spirit portrait]
Checklist:
- people: Exactly these people, each once: person A, person B.
- person-A: Person A looks like image 3: the same face, hair, build, clothing and props. Outfit: white cotton nightcap, long white nightshirt.
- person-B: Person B looks like image 4: the same face, hair, build and clothing.
- action: The panel shows: person A sits up in the four-poster bed at the centre; person B stands at the left of the bed holding the curtain aside; white light from person B's head floods the dark room. Eye-level camera from the foot of the bed. Person A: half sitting up in bed, propped on one elbow, eyes wide, mouth open in shock. Person B: standing at the bedside holding the bed curtain open, calm gaze on person A.
- room: The camera faces the back wall; every fixed object is where the room layout puts it: four-poster bed: back wall, centre; fireplace: right wall; window with heavy curtains: left wall; door: front wall.
- text: No text, letters, speech bubbles, captions, sound effects or signatures.
- frame: No border, frame line, margin or plain band: the artwork reaches all four edges.
- anatomy: No malformed faces, hands or bodies, and no person drawn twice.
```

**Example output**

```json
{
  "checks": [
    {"id": "people", "pass": true, "severity": "MINOR", "note": ""},
    {"id": "person-A", "pass": false, "severity": "CRITICAL", "note": "wears a black frock coat instead of a nightshirt"},
    {"id": "person-B", "pass": true, "severity": "MINOR", "note": ""},
    {"id": "action", "pass": true, "severity": "MINOR", "note": ""},
    {"id": "room", "pass": true, "severity": "MINOR", "note": ""},
    {"id": "text", "pass": true, "severity": "MINOR", "note": ""},
    {"id": "frame", "pass": true, "severity": "MINOR", "note": ""},
    {"id": "anatomy", "pass": true, "severity": "MINOR", "note": ""}
  ],
  "score": 55,
  "repair": "Replace the old man's black frock coat with a long white nightshirt and put a white nightcap on his head"
}
```

### 17. Panel repair

`ComicPrompts.repair(style, fix)`, sent with the failed panel as image 1 and the original references after it. `{fix}` is the review's `repair`.

**Template**

```text
{FULL_BLEED}
Edit image 1, a comic panel. Change only this: {repair}
Keep everything else as it is: the people, their poses, the room, the framing, the light and the art style. The other images are the references the panel was drawn from: the empty location and the people's looks. {NO_TEXT}

Art style: {cleaned style}
{FULL_BLEED}
```

**Example**

```text
One full-bleed illustration: the artwork runs to all four edges of the image, with no border, margin, frame line or band.
Edit image 1, a comic panel. Change only this: Replace the old man's black frock coat with a long white nightshirt and put a white nightcap on his head
Keep everything else as it is: the people, their poses, the room, the framing, the light and the art style. The other images are the references the panel was drawn from: the empty location and the people's looks. No text, letters, speech bubbles, captions, sound effects or signatures.

Art style: Graphic novel comic illustration in a whimsical middle-grade/YA indie comic style, …
One full-bleed illustration: the artwork runs to all four edges of the image, with no border, margin, frame line or band.
```

### 18. Panel redraw with fixes

`ComicPrompts.withFixes(panelPrompt, faults)`, used when the review gives no `repair`. The full #15 prompt gets one line appended; faults are the failed CRITICAL and MAJOR checks as `{id}: {note}`.

**Template**

```text
{panel prompt from #15}
An earlier drawing of this panel had these faults; avoid them: {id: note; id: note}.
```

**Example (appended line)**

```text
An earlier drawing of this panel had these faults; avoid them: people: person B is missing; action: person A stands by the window instead of sitting up in bed.
```

## Voice casting (Claude)

Claude never hears a voice. It first plans ElevenLabs voice-library searches per character (#19); the app runs them, then Claude picks one voice per character from the results by their text descriptions (#20). The book's title and author are never sent. Both prompts share this user-message preamble and character block:

```text
Book language: {ISO 639-1 code or "unknown"}
Setting: realism {REALISM}; period {period or "unknown"}; region {region or "unknown"}

Characters:
## Character id {id}
Name: {name}
Also called: {alias, alias}              ← when there are aliases
Sex: {MALE|FEMALE|UNDEFINED}
Appearance:
{- description — or "(none)"}
Role:
{- description — or "(none)"}
Lines they say:                          ← when there are sample lines
{- line}
User's wish for the voice: {text}        ← when the reader gave one
```

### 19. Voice search plan

Output schema: `VoiceSearchPlan` → `CharacterSearches` → `Search` (`search`, `gender`, `age`, `accent`).

**System prompt**

```text
You cast voices for the characters of a novel that is read aloud. You get the book's language and setting, and for each character their name, sex, what the book says about their appearance and role, sometimes lines they say, and sometimes the user's wish for the voice. Plan searches of the ElevenLabs voice library for each character.

- Give 1 to 3 searches per character, most specific first. search is 1 or 2 English words that a voice description would contain: a timbre, manner or kind of character, e.g. "raspy", "gruff", "soft", "villain" or "storyteller". Library descriptions rarely repeat a phrase, so never write a phrase or a name.
- gender: male or female from the character's sex; neutral or empty for UNDEFINED or a being without one.
- age: young, middle_aged or old when the book suggests it; otherwise empty.
- The user's wish wins over the book when they conflict.
- accent: only when the user's wish names an accent; otherwise empty. Never filter by the book's language: every voice speaks every language.
```

**Example user message**

```text
Book language: en
Setting: realism SUPERNATURAL; period 1840s, early Victorian era; region London, England

Characters:
## Character id 12
Name: Ebenezer Scrooge
Also called: Scrooge
Sex: MALE
Appearance:
- pointed nose, shrivelled cheek, thin blue lips
- frosty white hair and eyebrows, wiry chin
Role:
- counting-house owner, moneylender
Lines they say:
- Bah! Humbug!
- Are there no prisons?
User's wish for the voice: gravelly, with a British accent

## Character id 15
Name: Ghost of Christmas Past
Also called: the Spirit
Sex: UNDEFINED
Appearance:
- child-sized proportions
- long white hair down the back
Role:
(none)
Lines they say:
- I am the Ghost of Christmas Past.
```

**Example output**

```json
{
  "characters": [
    {"characterId": 12, "searches": [
      {"search": "gravelly", "gender": "male", "age": "old", "accent": "british"},
      {"search": "grumpy", "gender": "male", "age": "old", "accent": "british"},
      {"search": "raspy", "gender": "male", "age": "old", "accent": ""}
    ]},
    {"characterId": 15, "searches": [
      {"search": "ethereal", "gender": "", "age": "", "accent": ""},
      {"search": "soft", "gender": "neutral", "age": "young", "accent": ""}
    ]}
  ]
}
```

### 20. Voice choice

Output schema: `VoiceChoices` → `Choice` (`characterId`, `voiceId`, `reason`, `greeting`). The `greeting` is synthesized as the voice preview.

**System prompt**

```text
You cast voices for the characters of a novel that is read aloud. You get the book's language and setting, the characters (name, sex, appearance, role, sometimes lines they say and the user's wish for the voice) and, per character, candidate voices from the ElevenLabs voice library with their descriptions. You cannot hear the voices; choose by the descriptions.

- Choose one voice per character from that character's own candidates, copying its voice_id exactly.
- Match sex, apparent age, temperament and social role; the user's wish wins over the book.
- Never give two characters the same voice.
- Every voice speaks every language: a candidate's own language is only a tie-breaker, never a reason to reject it. Its accent carries over only when its language is the book's language, so an accent matters only then.
- reason: one English sentence on why the voice fits.
- greeting: the character introducing themselves in the book's language, as in "Hi! My name is <full name>.", with the full name inflected as that language requires. Use English when the language is unknown.
```

**User message template** — the shared preamble, with a candidate list after each character block (descriptions cut to 240 characters):

```text
Candidates:
- voice_id {id} | {name} | {gender, age, accent, language xx, descriptive, use case — or "no labels"} | {description or "no description"}
```

**Example user message (one character shown)**

```text
Book language: en
Setting: realism SUPERNATURAL; period 1840s, early Victorian era; region London, England

Characters:
## Character id 12
Name: Ebenezer Scrooge
[... character block as in #19 ...]
Candidates:
- voice_id 9fXkQ2rLmT | Harold | male, old, british, language en, gravelly, narrative_story | A gruff, gravelly older British man with a dry, clipped delivery.
- voice_id 4bNcW7yPaZ | Edwin | male, old, british, language en, calm, narrative_story | Warm, gentle grandfatherly storyteller.
```

**Example output**

```json
{
  "choices": [
    {"characterId": 12, "voiceId": "9fXkQ2rLmT",
     "reason": "A gruff, clipped old British voice suits a miserly, cold Victorian businessman.",
     "greeting": "Hi! My name is Ebenezer Scrooge."},
    {"characterId": 15, "voiceId": "7hDsR1vQkE",
     "reason": "A soft, airy voice fits a gentle childlike spirit.",
     "greeting": "Hi! My name is the Ghost of Christmas Past."}
  ]
}
```

### Line delivery → ElevenLabs audio tags

Not an LLM prompt, but the last step of the comic script's `delivery` field. `ElevenLabsSpeechClient.audioTags` turns the first 2 comma-separated directions into lowercase audio tags in front of the spoken text, sent to `eleven_v4`.

```text
delivery: "suspiciously, Frightened"  →  [suspiciously] [frightened] Long Past?
```

## Notes

The prompts share a few conventions; keep them when you edit one.

- **Structured output, not JSON instructions.** No Claude prompt describes the JSON shape. The Java record passed to `ClaudeStructuredCaller` is the schema, and its `@JsonPropertyDescription` annotations act as per-field instructions. Change a field's meaning in both the prompt and the annotation.
- **Exact quotes are machine-checked.** Extraction prompts insist on character-for-character quotes because code searches the book for them: exactly, then tolerantly, then approximately. A character observation whose quote is still not found has no position, so it is ignored when a character's looks are worked out.
- **English descriptions, original-language quotes.** Every description field is English so it can feed an image prompt; quotes, dialog and narration stay in the book's language.
- **No names past the script.** Claude writes no person names in visual fields, `ComicPrompts.withoutNames` strips any that slip through, and panel prompts call people "person A/B/C". The unfiltered inputs are listed under Comic images.
- **Refusal fallback.** The comic script and its review and repair, panel review and both voice prompts call the beta endpoint with `server-side-fallback-2026-07-01`, so a refused request can be answered by a fallback model. This does not help the voice prompts on their default claude-haiku-5-5: that model has no server-side fallback, so a refusal there stays a refusal.
- **Effort per pass.** `highlight.anthropic.effort.character` (medium) and `.scene` (low) cover #1–#5; #9 uses `highlight.comic.selection-effort`, #10 and #22 `script-effort`, #21 `script-review.effort`, #16 `review.effort`, #19–#20 `highlight.voice.casting.effort`.
- **Tests pin the text.** `PortraitPromptsTest`, `ComicPromptsTest`, `PanelReviewLoopTest` and the `*ServiceImplTest` classes for comics and portraits reference the image prompts, and the `Claude*ClientTest` classes check the user messages, so expect to update them with any wording change.

| To change | Edit |
| --- | --- |
| A Claude system prompt | the `static final String *_PROMPT` constant in its client under `ai/` or `voice/ai/` |
| What Claude receives per call | the `userMessage` / formatting helpers in the same client, and `PromptFormat` |
| Portrait image wording | `service/support/PortraitPrompts.java` |
| Comic image wording, review checklist | `service/support/ComicPrompts.java` |
| The art style | the `image_style` table (seeded in `V5__character_portraits.sql`) |
| Models and effort | `backend/src/main/resources/application.yml` or the matching environment variables |
