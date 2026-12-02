package com.highlight.service.support;

import com.highlight.ai.SynthesizedLocation;
import com.highlight.ai.WorldSynthesisInput.LocationSummary;
import com.highlight.entity.BookLocation;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LocationMergerTest {

	private static final Long BOOK_ID = 4L;

	private final LocationMerger merger = new LocationMerger();

	@Test
	void merge_mergedNamesShareOneLocation_leftOutNamesGetTheirOwn() {
		// given
		var summaries = List.of(
				new LocationSummary("Netherfield", List.of("large house")),
				new LocationSummary("Netherfield Park", List.of()),
				new LocationSummary("Longbourn", List.of(" ", "small estate")));
		var synthesized = List.of(new SynthesizedLocation(List.of(0, 1),
				" Georgian country house "));
		var expectedLocations = List.of(
				new LocationSnapshot(BOOK_ID, "Netherfield", "Georgian country house"),
				new LocationSnapshot(BOOK_ID, "Longbourn", "small estate"));
		var expectedNames = Map.of("netherfield", "Netherfield", "netherfield park", "Netherfield",
				"longbourn", "Longbourn");

		// when
		var actual = merger.merge(BOOK_ID, summaries, synthesized);

		// then
		assertEquals(expectedLocations, snapshots(actual.locations()));
		assertEquals(expectedNames, names(actual.byName()));
	}

	@Test
	void merge_firstIdNamesTheLocation() {
		// given
		var summaries = List.of(
				new LocationSummary("the house", List.of("large house")),
				new LocationSummary(" Netherfield ", List.of()));
		var synthesized = List.of(new SynthesizedLocation(List.of(1, 0), " "));
		var expected = List.of(new LocationSnapshot(BOOK_ID, "Netherfield", "large house"));

		// when
		var actual = merger.merge(BOOK_ID, summaries, synthesized);

		// then
		assertEquals(expected, snapshots(actual.locations()));
	}

	@Test
	void merge_unknownRepeatedOrMissingIds_shouldBeIgnored() {
		// given
		var summaries = List.of(
				new LocationSummary("Meryton", List.of("market town")),
				new LocationSummary("Lucas Lodge", List.of()));
		var synthesized = List.of(
				new SynthesizedLocation(List.of(7, -1), "an invented place"),
				new SynthesizedLocation(Arrays.asList(0, null), null),
				new SynthesizedLocation(List.of(0), "the same place again"),
				new SynthesizedLocation(List.of(), "no place"));
		var expected = Map.of("meryton", "Meryton", "lucas lodge", "Lucas Lodge");

		// when
		var actual = merger.merge(BOOK_ID, summaries, synthesized);

		// then
		assertEquals(expected, names(actual.byName()));
	}

	@Test
	void merge_locationsFoundByAnyNameIgnoringCase() {
		// given
		var summaries = List.of(new LocationSummary("Meryton", List.of()),
				new LocationSummary("Meryton assembly rooms", List.of()));
		var synthesized = List.of(new SynthesizedLocation(List.of(0, 1), "market town"));

		// when
		var actual = merger.merge(BOOK_ID, summaries, synthesized).find(" Meryton Assembly Rooms ");

		// then
		assertEquals("Meryton", actual.getName());
	}

	@Test
	void merge_noLocations_empty() {
		// when
		var actual = merger.merge(BOOK_ID, List.of(), List.of());

		// then
		assertEquals(new MergedLocations(List.of(), Map.of()), actual);
	}

	private static List<LocationSnapshot> snapshots(List<BookLocation> locations) {
		return locations.stream()
				.map(location -> new LocationSnapshot(location.getBookId(), location.getName(),
						location.getVisualDescription()))
				.toList();
	}

	private static Map<String, String> names(Map<String, BookLocation> byName) {
		var names = new TreeMap<String, String>();
		byName.forEach((name, location) -> names.put(name, location.getName()));
		return names;
	}

	record LocationSnapshot(Long bookId, String name, String visualDescription) {
	}
}
