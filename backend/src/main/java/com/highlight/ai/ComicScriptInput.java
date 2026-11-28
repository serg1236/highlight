package com.highlight.ai;

import com.highlight.entity.CharacterSex;
import com.highlight.entity.TimeOfDay;

import java.util.List;

/**
 * What the script call adapts.
 *
 * @param before          book text just before the scene, for context only
 * @param scene           the scene text that is adapted
 * @param after           book text just after the scene, for context only
 * @param cast            characters present in the scene
 * @param otherCharacters the rest of the book's characters, for speakers the scene index missed
 * @param request         the reader's request; null when none
 * @param panelCount      panels to write; null lets the model choose between 2 and 10
 */
public record ComicScriptInput(String before, String scene, String after, String location,
							   String locationDescription, TimeOfDay timeOfDay, String setting, List<CastMember> cast,
							   List<RosterEntry> otherCharacters, String request, Integer panelCount) {

	public record CastMember(String name, List<String> aliases, CharacterSex sex, boolean speaks) {
	}
}
