package com.highlight.service.support;

import com.highlight.entity.CharacterObservation;
import com.highlight.entity.ObservationCategory;
import com.highlight.entity.ObservationKind;

import java.util.*;
import java.util.function.BinaryOperator;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * What a character looks like at a point of the story, from their cited observations. Observations whose quote could
 * not be located have no offset and are ignored everywhere. A temporary observation (an injury, blood, torn clothes)
 * expires at the end of the scene it is stated in; from then on the category shows its previous observation again.
 * <p>
 * Observations of one category stated in one passage describe things shown together (a pointed nose and a wiry
 * chin, a belt and a branch carried in the hand), so the drawn state keeps all of them. A passage ends where the next
 * observation of the category starts more than {@link #PASSAGE_LENGTH} characters after the previous one or is an
 * explicit change; a garment put on or taken off therefore replaces what was shown before.
 */
public final class CharacterStates {

	/**
	 * Largest gap, in characters of book text, between consecutive observations of one category in one passage:
	 * about a long paragraph.
	 */
	static final int PASSAGE_LENGTH = 1000;

	private CharacterStates() {
	}

	/**
	 * For each category, the observation with the greatest start offset not after {@code offset} that has not
	 * expired there.
	 */
	public static Map<ObservationCategory, CharacterObservation> latestAt(Collection<CharacterObservation> observations,
																		  SceneBoundaries scenes, int offset) {
		return located(observations)
				.filter(observation -> observation.getStartOffset() <= offset)
				.filter(observation -> !observation.isTemporary() || expiry(observation, scenes) > offset)
				.collect(Collectors.toMap(CharacterObservation::getCategory, observation -> observation, later(),
						() -> new EnumMap<>(ObservationCategory.class)));
	}

	/**
	 * The state to draw at {@code offset}: the passage of the latest observation of each category, or, for a category
	 * not yet observed there, the passage of the earliest lasting one of the book. A later description beats an
	 * invented detail, but a temporary state from elsewhere in the story is never borrowed.
	 */
	public static List<CharacterObservation> stateAt(Collection<CharacterObservation> observations,
													 SceneBoundaries scenes, int offset) {
		var anchors = located(observations)
				.filter(observation -> !observation.isTemporary())
				.collect(Collectors.toMap(CharacterObservation::getCategory, observation -> observation,
						(earliest, candidate) -> earliest, () -> new EnumMap<>(ObservationCategory.class)));
		var latest = latestAt(observations, scenes, offset);
		anchors.putAll(latest);
		return anchors.values().stream()
				.flatMap(anchor -> passageOf(observations, anchor)
						.filter(member -> anchor == latest.get(anchor.getCategory())
								? isShownAt(member, scenes, offset)
								: !member.isTemporary()))
				.sorted(Comparator.comparing(CharacterObservation::getCategory))
				.toList();
	}

	/**
	 * Where the visible state at {@code offset} last changed: the greatest of the start offsets of the latest
	 * appearance and clothing observations and the expiries of temporary ones that were still shown when they
	 * expired, or 0 when there are none. Two offsets with the same change point have the same visible state, because
	 * no appearance or clothing observation starts or visibly expires between them.
	 */
	public static int changePoint(Collection<CharacterObservation> observations, SceneBoundaries scenes, int offset) {
		var lastStart = latestAt(observations, scenes, offset).values().stream()
				.filter(observation -> observation.getKind() != ObservationKind.ROLE)
				.mapToInt(CharacterObservation::getStartOffset);
		var lastExpiry = located(observations)
				.filter(observation -> observation.isTemporary() && observation.getKind() != ObservationKind.ROLE)
				.filter(observation -> expiry(observation, scenes) <= offset)
				.filter(observation -> shownUntilExpiry(observations, scenes, observation))
				.mapToInt(observation -> expiry(observation, scenes));
		return IntStream.concat(lastStart, lastExpiry).max().orElse(0);
	}

	public static boolean hasLocatedAppearance(Collection<CharacterObservation> observations) {
		return located(observations).anyMatch(observation -> observation.getKind() == ObservationKind.APPEARANCE);
	}

	/**
	 * True when the book describes anything about the character (appearance, clothing or role), so a portrait can
	 * build on it.
	 */
	public static boolean hasLocatedObservation(Collection<CharacterObservation> observations) {
		return located(observations).findAny().isPresent();
	}

	private static int expiry(CharacterObservation observation, SceneBoundaries scenes) {
		return scenes.endAfter(observation.getStartOffset());
	}

	/**
	 * False when a later observation of the same category from another passage replaced the temporary one before it
	 * expired, so its expiry changes nothing visible.
	 */
	private static boolean shownUntilExpiry(Collection<CharacterObservation> observations, SceneBoundaries scenes,
											CharacterObservation temporary) {
		var shown = latestAt(observations, scenes, expiry(temporary, scenes) - 1).get(temporary.getCategory());
		return passageOf(observations, shown).anyMatch(member -> member == temporary);
	}

	private static boolean isShownAt(CharacterObservation observation, SceneBoundaries scenes, int offset) {
		return observation.getStartOffset() <= offset
			   && (!observation.isTemporary() || expiry(observation, scenes) > offset);
	}

	/**
	 * The located observations of the anchor's category in the anchor's passage, in story order.
	 */
	private static Stream<CharacterObservation> passageOf(Collection<CharacterObservation> observations,
														  CharacterObservation anchor) {
		var passages = new ArrayList<List<CharacterObservation>>();
		CharacterObservation previous = null;
		for (var observation : located(observations)
				.filter(candidate -> candidate.getCategory() == anchor.getCategory())
				.toList()) {
			if (previous == null || observation.isExplicitChange()
				|| observation.getStartOffset() - previous.getStartOffset() > PASSAGE_LENGTH) {
				passages.add(new ArrayList<>());
			}
			passages.getLast().add(observation);
			previous = observation;
		}
		return passages.stream()
				.filter(passage -> passage.contains(anchor))
				.flatMap(List::stream);
	}

	private static Stream<CharacterObservation> located(Collection<CharacterObservation> observations) {
		return observations.stream()
				.filter(observation -> observation.getStartOffset() != null)
				.sorted(Comparator.comparing(CharacterObservation::getStartOffset)
						.thenComparing(CharacterObservation::getId, Comparator.nullsLast(Comparator.naturalOrder())));
	}

	private static BinaryOperator<CharacterObservation> later() {
		return (first, second) -> second.getStartOffset() >= first.getStartOffset() ? second : first;
	}
}
