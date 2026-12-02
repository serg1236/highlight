import type { ObservationCategory, TimeOfDay } from '../api/types';

/** Position in the book as "12% in". */
export const percentIn = (offset: number | null | undefined, charCount: number): string | null => {
	if (offset == null || !charCount) return null;
	return `${Math.min(100, Math.round((offset / charCount) * 100))}% in`;
};

const CATEGORY: Record<ObservationCategory, string> = {
	HAIR: 'Hair', EYES: 'Eyes', FACE: 'Face', SKIN: 'Skin', BUILD: 'Build', HEIGHT: 'Height', AGE: 'Age', MARKS: 'Marks',
	OTHER: 'Other', OUTFIT: 'Outfit', TOP: 'Top', BOTTOM: 'Bottom', OUTERWEAR: 'Outerwear', FOOTWEAR: 'Footwear',
	HEADWEAR: 'Headwear', ACCESSORY: 'Accessory', OCCUPATION: 'Occupation', SOCIAL_CLASS: 'Class',
};
export const categoryLabel = (c: ObservationCategory): string => CATEGORY[c] ?? c;

export const TIME_OF_DAY: Record<TimeOfDay, { icon: string; label: string } | null> = {
	DAWN: { icon: 'dawn', label: 'Dawn' },
	DAY: { icon: 'sun', label: 'Day' },
	EVENING: { icon: 'dawn', label: 'Evening' },
	NIGHT: { icon: 'moon', label: 'Night' },
	UNKNOWN: null,
};

export const capitalize = (s: string): string => s.charAt(0) + s.slice(1).toLowerCase().replace(/_/g, ' ');

/** Short name for chips: "Elizabeth Bennet" → "Elizabeth", but "Mr Darcy" stays whole. */
export const shortName = (name: string): string => {
	const parts = name.split(' ');
	return /^(Mr|Mrs|Miss|Ms|Dr|Sir|Lady|Lord)\.?$/.test(parts[0]) ? name : parts[0];
};

export const languageName = (code: string | null): string | null => {
	if (!code) return null;
	try {
		return new Intl.DisplayNames(['en'], { type: 'language' }).of(code) ?? code;
	} catch {
		return code;
	}
};

export const fileSafe = (s: string): string =>
	s.trim().toLowerCase().replace(/[^\p{L}\p{N}]+/gu, '-').replace(/^-+|-+$/g, '').slice(0, 60) || 'comic';

/** "29 Nov, 15:18" in the reader's locale. */
export const dateTime = (iso: string): string =>
	new Date(iso).toLocaleString(undefined, { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' });
