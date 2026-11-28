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
 */
public final class CharacterStates {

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
	 * The state to draw at {@code offset}: the latest observation of each category, or, for a category not yet
	 * observed there, the earliest lasting one of the book. A later description beats an invented detail, but a
	 * temporary state from elsewhere in the story is never borrowed.
	 */
	public static List<CharacterObservation> stateAt(Collection<CharacterObservation> observations,
													 SceneBoundaries scenes, int offset) {
		var state = latestAt(observations, scenes, offset);
		located(observations)
				.filter(observation -> !observation.isTemporary())
				.forEach(observation -> state.merge(observation.getCategory(), observation,
						(current, candidate) -> current));
		return state.values().stream()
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
	 * False when a later observation of the same category replaced the temporary one before it expired, so its
	 * expiry changes nothing visible.
	 */
	private static boolean shownUntilExpiry(Collection<CharacterObservation> observations, SceneBoundaries scenes,
											CharacterObservation temporary) {
		var shown = latestAt(observations, scenes, expiry(temporary, scenes) - 1).get(temporary.getCategory());
		return shown == temporary;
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
