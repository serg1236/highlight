package com.highlight.service.support;

import com.highlight.ai.SynthesizedLocation;
import com.highlight.ai.WorldSynthesisInput.LocationSummary;
import com.highlight.entity.BookLocation;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Turns the location names the scenes used and the model's grouping of them into one location per place. The model
 * refers to a name by its position in {@code summaries}; a location is named by its first id. The model's answer is
 * treated defensively: unknown ids are ignored, an id is used once, and names the model left out become their own
 * location.
 */
@Component
public class LocationMerger {

	/**
	 * @param summaries the names sent to the model, in the same order; each name once, ignoring case
	 */
	public MergedLocations merge(Long bookId, List<LocationSummary> summaries, List<SynthesizedLocation> synthesized) {
		var locations = new ArrayList<BookLocation>();
		var byName = new HashMap<String, BookLocation>();
		var assigned = new HashSet<Integer>();
		for (var place : synthesized) {
			var members = place.ids().stream()
					.filter(id -> id != null && id >= 0 && id < summaries.size())
					.filter(assigned::add)
					.map(summaries::get)
					.toList();
			if (!members.isEmpty()) {
				add(bookId, members, place.visualDescription(), locations, byName);
			}
		}
		for (var id = 0; id < summaries.size(); id++) {
			if (assigned.add(id)) {
				add(bookId, List.of(summaries.get(id)), null, locations, byName);
			}
		}
		return new MergedLocations(List.copyOf(locations), Map.copyOf(byName));
	}

	private static void add(Long bookId, List<LocationSummary> members, String description,
							List<BookLocation> locations, Map<String, BookLocation> byName) {
		var location = BookLocation.builder()
				.bookId(bookId)
				.name(members.getFirst().name().strip())
				.visualDescription(isBlank(description) ? firstDescription(members) : description.strip())
				.build();
		locations.add(location);
		members.forEach(member -> byName.put(MergedLocations.key(member.name()), location));
	}

	private static String firstDescription(List<LocationSummary> summaries) {
		return summaries.stream()
				.flatMap(summary -> summary.descriptions().stream())
				.filter(Objects::nonNull)
				.map(String::strip)
				.filter(description -> !description.isEmpty())
				.findFirst()
				.orElse(null);
	}

	private static boolean isBlank(String value) {
		return value == null || value.isBlank();
	}
}
