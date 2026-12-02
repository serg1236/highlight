package com.highlight.voice.ai;

import com.highlight.ai.PortraitDescriptionInput.SettingSummary;

import java.util.List;

/**
 * Characters of one book to cast at once, so they get different voices.
 *
 * @param language the book's language (e.g. {@code uk} or {@code en-GB}); null when unknown
 * @param setting  null when the book has no setting
 */
public record VoiceCastingInput(String language, SettingSummary setting, List<CastingSubject> characters) {
}
