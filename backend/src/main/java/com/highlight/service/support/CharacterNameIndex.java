package com.highlight.service.support;

import java.util.Collection;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * Looks characters up by canonical name or alias, ignoring case and surrounding spaces. A name shared by several
 * characters matches none of them.
 */
public final class CharacterNameIndex<T> {

	private final Map<String, Optional<T>> index;

	private CharacterNameIndex(Map<String, Optional<T>> index) {
		this.index = index;
	}

	/**
	 * @param names every name of a character: its canonical name and aliases
	 */
	public static <T> CharacterNameIndex<T> of(Collection<T> characters, Function<T, Stream<String>> names) {
		var index = new HashMap<String, Optional<T>>();
		for (var character : characters) {
			names.apply(character)
					.filter(name -> name != null && !name.isBlank())
					.map(CharacterNameIndex::key)
					.distinct()
					.forEach(name -> index.merge(name, Optional.of(character),
							(existing, added) -> existing.equals(added) ? existing : Optional.empty()));
		}
		return new CharacterNameIndex<>(index);
	}

	/**
	 * The only character with this name; empty when the name is blank, unknown or ambiguous.
	 */
	public Optional<T> find(String name) {
		if (name == null || name.isBlank()) {
			return Optional.empty();
		}
		return index.getOrDefault(key(name), Optional.empty());
	}

	/**
	 * Why {@link #find} found nothing, for logs: {@code ambiguous} or {@code unknown}.
	 */
	public String missReason(String name) {
		return name != null && index.containsKey(key(name)) ? "ambiguous" : "unknown";
	}

	private static String key(String name) {
		return name.strip().toLowerCase(Locale.ROOT);
	}
}
