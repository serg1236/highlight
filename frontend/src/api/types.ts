/* Types of the highlight backend API, copied from backend/API.md §10. */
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
  /** When the book was archived, which makes it read-only; null while it is on the shelf. */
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
  /** The voice the character speaks with in voiced comics; null until it has one. */
  voice: CharacterVoice | null;
}

export interface CharacterVoice {
  /** ElevenLabs voice id. */
  voiceId: string;
  name: string | null;
  /** What the voice sounds like, from the voice library. */
  description: string | null;
  /** Why the AI chose it; null for a voice picked from the default pool. */
  reason: string | null;
  /** The wish the voice was chosen for; null when chosen from the book alone. */
  prompt: string | null;
  /** The character introducing themselves in this voice; changes with the voice. */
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

/** A bubble as the server stores it: fractions (0–1) of the image from its top-left corner. */
export interface SavedBubble {
  lineIndex: number;
  text: string;
  x: number;
  y: number;
  width: number;
  /** Null until the reader resizes the bubble. */
  height: number | null;
  tailX: number;
  tailY: number;
  seed: number;
}

export interface SavedCaption { lineIndex: number; text: string }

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
  /** The reader's saved bubbles; null when never edited or the image has no bubble area. */
  bubbles: SavedBubble[] | null;
  /** The reader's saved caption lines; null when never edited or the image has a bubble area. */
  captions: SavedCaption[] | null;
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
  /** English directions for how the line is said (e.g. "whispers, frightened"); null when neutral. */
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
  /** Narrator's words spoken before the panel's dialog; never lettered. */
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

/** One spoken segment of a comic: a panel's narration (lineIndex null) or one of its dialog lines. */
export interface NarrationSegment {
  clipId: number | null;
  panelId: number;
  panelIndex: number;
  lineIndex: number | null;
  kind: 'NARRATION' | 'DIALOG';
  speakerName: string | null;
  status: SegmentStatus;
  /** Audio of the last generated clip; set when the status is READY or STALE. */
  audioUrl: string | null;
  durationMs: number | null;
}

export interface Narration {
  comicId: number;
  status: NarrationStatus;
  costUsd: number;
  /** Playback order: per panel, its narration first, then its lines. */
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
export interface PortraitEditRequest { prompt: string }

/** Application error (application/problem+json). */
export interface Problem { type: string; title: string; status: number; detail: string; instance: string }
/** Framework error (validation, malformed request). */
export interface FrameworkError { timestamp: string; status: number; error: string; path: string }

/** Image to show for a panel: the highest-version READY image. */
export const currentPanelImage = (panel: Panel): PanelImage | undefined =>
  panel.images.filter(i => i.status === 'READY').sort((a, b) => b.version - a.version)[0];
