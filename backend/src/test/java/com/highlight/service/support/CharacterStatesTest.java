package com.highlight.service.support;

import com.highlight.entity.CharacterObservation;
import com.highlight.entity.ObservationCategory;
import com.highlight.entity.ObservationKind;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class CharacterStatesTest {

	private static final CharacterObservation LONG_HAIR = observation(1L, ObservationKind.APPEARANCE,
			ObservationCategory.HAIR, 10);

	private static final CharacterObservation COAT = observation(2L, ObservationKind.CLOTHING,
			ObservationCategory.OUTERWEAR, 30);

	private static final CharacterObservation SHORT_HAIR = observation(3L, ObservationKind.APPEARANCE,
			ObservationCategory.HAIR, 50);

	private static final CharacterObservation GOVERNESS = observation(4L, ObservationKind.ROLE,
			ObservationCategory.OCCUPATION, 70);

	private static final CharacterObservation UNLOCATED_HAT = observation(5L, ObservationKind.CLOTHING,
			ObservationCategory.HEADWEAR, null);

	private static final List<CharacterObservation> ALL = List.of(GOVERNESS, SHORT_HAIR, UNLOCATED_HAT, COAT,
			LONG_HAIR);

	/**
	 * Scenes end at 40, 80 and 120.
	 */
	private static final SceneBoundaries SCENES = new SceneBoundaries(List.of(40, 80, 120));

	private static final CharacterObservation BRUISE = temporary(observation(8L, ObservationKind.APPEARANCE,
			ObservationCategory.MARKS, 45));

	private static final CharacterObservation TORN_COAT = temporary(observation(9L, ObservationKind.CLOTHING,
			ObservationCategory.OUTERWEAR, 90));

	@Test
	void latestAt_latestPerCategoryNotAfterOffset() {
		assertEquals(Map.of(ObservationCategory.HAIR, SHORT_HAIR, ObservationCategory.OUTERWEAR, COAT),
				CharacterStates.latestAt(ALL, SceneBoundaries.NONE, 60));
	}

	@Test
	void latestAt_sameOffset_laterIdWins() {
		var curls = observation(6L, ObservationKind.APPEARANCE, ObservationCategory.HAIR, 10);

		assertEquals(Map.of(ObservationCategory.HAIR, curls),
				CharacterStates.latestAt(List.of(curls, LONG_HAIR), SceneBoundaries.NONE, 10));
	}

	@Test
	void latestAt_temporaryBeforeEndOfItsScene_isShown() {
		assertEquals(Map.of(ObservationCategory.HAIR, SHORT_HAIR, ObservationCategory.OUTERWEAR, TORN_COAT,
						ObservationCategory.OCCUPATION, GOVERNESS),
				CharacterStates.latestAt(withTemporaries(), SCENES, 119));
	}

	@Test
	void latestAt_temporaryAfterEndOfItsScene_previousObservationShownAgain() {
		assertEquals(Map.of(ObservationCategory.HAIR, SHORT_HAIR, ObservationCategory.OUTERWEAR, COAT,
						ObservationCategory.OCCUPATION, GOVERNESS),
				CharacterStates.latestAt(withTemporaries(), SCENES, 120));
	}

	@Test
	void latestAt_noSceneEndsAfterTemporary_neverExpires() {
		assertEquals(Map.of(ObservationCategory.MARKS, BRUISE),
				CharacterStates.latestAt(List.of(BRUISE), SceneBoundaries.NONE, 1000));
	}

	@Test
	void stateAt_neverBorrowsTemporaryObservationFromElsewhere() {
		assertEquals(List.of(LONG_HAIR, COAT, GOVERNESS), CharacterStates.stateAt(withTemporaries(), SCENES, 20));
	}

	@Test
	void stateAt_activeTemporary_isPartOfState() {
		assertEquals(List.of(SHORT_HAIR, BRUISE, COAT, GOVERNESS),
				CharacterStates.stateAt(withTemporaries(), SCENES, 60));
	}

	@ParameterizedTest(name = "offset {0} -> {1}")
	@CsvSource({"44, 30", "45, 45", "50, 50", "79, 50", "80, 80", "90, 90", "119, 90", "120, 120", "1000, 120"})
	void changePoint_temporaryExpiry_isChangePoint(int offset, int expected) {
		assertEquals(expected, CharacterStates.changePoint(withTemporaries(), SCENES, offset));
	}

	@Test
	void changePoint_temporaryReplacedBeforeExpiry_expiryIsNoChange() {
		var wetHair = temporary(observation(10L, ObservationKind.APPEARANCE, ObservationCategory.HAIR, 45));
		var curls = observation(11L, ObservationKind.APPEARANCE, ObservationCategory.HAIR, 60);

		assertEquals(60, CharacterStates.changePoint(List.of(LONG_HAIR, wetHair, curls), SCENES, 100));
	}

	@Test
	void stateAt_fillsUnobservedCategoriesWithEarliestOfBook() {
		assertEquals(List.of(LONG_HAIR, COAT, GOVERNESS), CharacterStates.stateAt(ALL, SceneBoundaries.NONE, 20));
	}

	@Test
	void stateAt_beforeAnyObservation_usesEarliestOfEachCategory() {
		assertEquals(List.of(LONG_HAIR, COAT, GOVERNESS), CharacterStates.stateAt(ALL, SceneBoundaries.NONE, 0));
	}

	@ParameterizedTest(name = "offset {0} -> {1}")
	@CsvSource({"0, 0", "10, 10", "29, 10", "30, 30", "49, 30", "50, 50", "1000, 50"})
	void changePoint_ignoresRoleAndUnlocatedObservations(int offset, int expected) {
		assertEquals(expected, CharacterStates.changePoint(ALL, SceneBoundaries.NONE, offset));
	}

	@Test
	void hasLocatedAppearance() {
		var unlocatedHair = observation(7L, ObservationKind.APPEARANCE, ObservationCategory.HAIR, null);

		assertTrue(CharacterStates.hasLocatedAppearance(ALL));
		assertFalse(CharacterStates.hasLocatedAppearance(List.of(COAT, GOVERNESS, unlocatedHair)));
	}

	@Test
	void hasLocatedObservation_clothingOrRoleWithoutAppearance_isTrue() {
		assertTrue(CharacterStates.hasLocatedObservation(List.of(COAT)));
		assertTrue(CharacterStates.hasLocatedObservation(List.of(GOVERNESS, UNLOCATED_HAT)));
	}

	@Test
	void hasLocatedObservation_onlyUnlocatedOrNone_isFalse() {
		assertFalse(CharacterStates.hasLocatedObservation(List.of(UNLOCATED_HAT)));
		assertFalse(CharacterStates.hasLocatedObservation(List.of()));
	}

	private static List<CharacterObservation> withTemporaries() {
		return List.of(GOVERNESS, SHORT_HAIR, UNLOCATED_HAT, COAT, LONG_HAIR, BRUISE, TORN_COAT);
	}

	private static CharacterObservation temporary(CharacterObservation observation) {
		observation.setTemporary(true);
		return observation;
	}

	private static CharacterObservation observation(Long id, ObservationKind kind, ObservationCategory category,
													Integer startOffset) {
		return CharacterObservation.builder().id(id).kind(kind).category(category).description("d" + id)
				.quote("q" + id).startOffset(startOffset).build();
	}
}
