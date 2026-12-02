package com.highlight.voice.service.support;

import com.highlight.ai.ExtractionResponse;
import com.highlight.ai.TokenUsage;
import com.highlight.entity.CharacterSex;
import com.highlight.voice.ai.CastingSubject;
import com.highlight.voice.ai.LibraryVoice;
import com.highlight.voice.ai.VoiceCastingClient;
import com.highlight.voice.ai.VoiceCastingInput;
import com.highlight.voice.ai.VoiceChoices;
import com.highlight.voice.ai.VoiceLibraryClient;
import com.highlight.voice.ai.VoiceSearch;
import com.highlight.voice.ai.VoiceSearchPlan;
import com.highlight.voice.config.VoiceProperties;
import com.highlight.voice.config.VoiceProperties.Voice;
import com.highlight.voice.service.support.VoiceCastingStore.CastingBatch;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AiVoiceCasterTest {

	private static final Long BOOK_ID = 1L;

	private static final String NARRATOR = "narrator";

	private static final TokenUsage USAGE = new TokenUsage(10, 5);

	private static final CastingRequest TARAS_REQUEST = new CastingRequest(5L, null, List.of(), false);

	private static final CastingRequest REPLACE_TARAS = new CastingRequest(5L, null, List.of(), true);

	private static final CastingRequest OSTAP_REQUEST = new CastingRequest(6L, null, List.of(), false);

	private static final CastingSubject TARAS = subject(5L, CharacterSex.MALE);

	private static final CastingSubject OSTAP = subject(6L, CharacterSex.MALE);

	private static final LibraryVoice OLD_WARRIOR = voice("lib-1", "An old warrior.", false);

	private static final LibraryVoice DEEP_BASS = voice("lib-2", null, true);

	private static final VoiceSearch WARRIOR_SEARCH = new VoiceSearch("old warrior", "male", "old", null, 20);

	@Mock
	private VoiceCastingStore store;

	@Mock
	private VoiceCastingClient castingClient;

	@Mock
	private VoiceLibraryClient libraryClient;

	private AiVoiceCaster caster;

	@BeforeEach
	void setUp() {
		var properties = new VoiceProperties("key", "http://localhost", "eleven_v4", "mp3_44100_128",
				Duration.ofSeconds(10), 1, new VoiceProperties.Pricing(BigDecimal.ONE), NARRATOR,
				new VoiceProperties.Voices(List.of(new Voice("m1", "M1")), List.of(new Voice("f1", "F1")),
						List.of(new Voice("n1", "N1"))),
				new VoiceProperties.Casting(true, "claude-sonnet-5-5", "medium", 20, 10, 25), "Hi! My name is %s.");
		caster = new AiVoiceCaster(store, castingClient, libraryClient, properties);
	}

	@Test
	void cast_excludesNarratorAndVoicesOfOtherCharacters() {
		// given
		var input = input(TARAS);
		givenBatch(input, Map.of(), Set.of("used"));
		givenPlan(input, plan(5L, new VoiceSearchPlan.Search("old warrior", "male", "old", "")));
		when(libraryClient.search(WARRIOR_SEARCH)).thenReturn(List.of(voice("used", null, false),
				voice(NARRATOR, null, false), OLD_WARRIOR, DEEP_BASS));
		when(castingClient.choose(input, Map.of(5L, List.of(OLD_WARRIOR, DEEP_BASS))))
				.thenReturn(new ExtractionResponse<>(new VoiceChoices(List.of()), USAGE));

		// when
		caster.cast(BOOK_ID, List.of(TARAS_REQUEST));

		// then
		verify(castingClient).choose(input, Map.of(5L, List.of(OLD_WARRIOR, DEEP_BASS)));
	}

	@Test
	void cast_replacingVoice_neverOffersCurrentVoice() {
		// given
		var input = input(TARAS);
		givenBatch(List.of(REPLACE_TARAS), input, Map.of(5L, "lib-1"), Set.of());
		givenPlan(input, plan(5L, new VoiceSearchPlan.Search("old warrior", "male", "old", "")));
		when(libraryClient.search(WARRIOR_SEARCH)).thenReturn(List.of(OLD_WARRIOR, DEEP_BASS));
		when(castingClient.choose(input, Map.of(5L, List.of(DEEP_BASS))))
				.thenReturn(new ExtractionResponse<>(new VoiceChoices(List.of()), USAGE));

		// when
		caster.cast(BOOK_ID, List.of(REPLACE_TARAS));

		// then
		verify(castingClient).choose(input, Map.of(5L, List.of(DEEP_BASS)));
	}

	@Test
	void cast_validChoice_addsVoiceToAccountAndAssignsIt() {
		// given
		var input = input(TARAS);
		givenFoundOldWarrior(input);
		givenChoice(input, Map.of(5L, List.of(OLD_WARRIOR)), new VoiceChoices.Choice(5L, "lib-1", " Fits. ",
				"Привіт! Мене звати Тарас."));
		when(libraryClient.addToAccount(OLD_WARRIOR)).thenReturn("acc-1");

		// when
		caster.cast(BOOK_ID, List.of(TARAS_REQUEST));

		// then
		verify(store).assign(5L, new CastVoice("acc-1", "Voice lib-1", "An old warrior.", "Fits.", null,
				"Привіт! Мене звати Тарас."));
	}

	@Test
	void cast_validChoice_returnsAccountVoiceId() {
		// given
		var input = input(TARAS);
		givenFoundOldWarrior(input);
		givenChoice(input, Map.of(5L, List.of(OLD_WARRIOR)), new VoiceChoices.Choice(5L, "lib-1", "Fits.", ""));
		when(libraryClient.addToAccount(OLD_WARRIOR)).thenReturn("acc-1");

		// when
		var actual = caster.cast(BOOK_ID, List.of(TARAS_REQUEST));

		// then
		assertEquals(Map.of(5L, "acc-1"), actual);
	}

	@Test
	void cast_voiceAlreadyInAccount_assignsWithoutAddingAndUsesLabelsAsDescription() {
		// given
		var input = input(TARAS);
		givenBatch(input, Map.of(), Set.of());
		givenPlan(input, plan(5L, new VoiceSearchPlan.Search("deep bass", "MALE", "Middle aged", "Scottish")));
		when(libraryClient.search(new VoiceSearch("deep bass", "male", "middle_aged", "scottish", 20)))
				.thenReturn(List.of(DEEP_BASS));
		givenChoice(input, Map.of(5L, List.of(DEEP_BASS)), new VoiceChoices.Choice(5L, "lib-2", "Deep.", null));

		// when
		caster.cast(BOOK_ID, List.of(TARAS_REQUEST));

		// then
		verify(store).assign(5L, new CastVoice("lib-2", "Voice lib-2", "male, old, deep", "Deep.", null, null));
	}

	@Test
	void cast_unknownGenderInPlan_searchesByCharacterSex() {
		// given
		var input = input(TARAS);
		givenBatch(input, Map.of(), Set.of());
		givenPlan(input, plan(5L, new VoiceSearchPlan.Search("old warrior", "man", "ancient", "")));
		when(libraryClient.search(new VoiceSearch("old warrior", "male", null, null, 20))).thenReturn(List.of());
		when(libraryClient.search(new VoiceSearch(null, "male", null, null, 20))).thenReturn(List.of());

		// when
		caster.cast(BOOK_ID, List.of(TARAS_REQUEST));

		// then
		verify(libraryClient).search(new VoiceSearch("old warrior", "male", null, null, 20));
	}

	@Test
	void cast_plannedSearchesFindNothing_searchesByGenderOnly() {
		// given
		var input = input(TARAS);
		givenBatch(input, Map.of(), Set.of());
		givenPlan(input, plan(5L, new VoiceSearchPlan.Search("old warrior", "male", "old", "")));
		when(libraryClient.search(WARRIOR_SEARCH)).thenReturn(List.of());
		when(libraryClient.search(new VoiceSearch(null, "male", "old", null, 20))).thenReturn(List.of());
		when(libraryClient.search(new VoiceSearch(null, "male", null, null, 20))).thenReturn(List.of(DEEP_BASS));
		when(castingClient.choose(input, Map.of(5L, List.of(DEEP_BASS))))
				.thenReturn(new ExtractionResponse<>(new VoiceChoices(List.of()), USAGE));

		// when
		caster.cast(BOOK_ID, List.of(TARAS_REQUEST));

		// then
		verify(castingClient).choose(input, Map.of(5L, List.of(DEEP_BASS)));
	}

	@Test
	void cast_fewMatches_addsVoicesOfLooserSearchesAfterSpecificOnes() {
		// given
		var input = input(TARAS);
		givenFoundOldWarrior(input);
		when(libraryClient.search(new VoiceSearch(null, "male", "old", null, 20)))
				.thenReturn(List.of(DEEP_BASS, OLD_WARRIOR));
		var deepVoice = voice("lib-3", null, false);
		when(libraryClient.search(new VoiceSearch(null, "male", null, null, 20))).thenReturn(List.of(deepVoice));
		when(castingClient.choose(input, Map.of(5L, List.of(OLD_WARRIOR, DEEP_BASS, deepVoice))))
				.thenReturn(new ExtractionResponse<>(new VoiceChoices(List.of()), USAGE));

		// when
		caster.cast(BOOK_ID, List.of(TARAS_REQUEST));

		// then
		verify(castingClient).choose(input, Map.of(5L, List.of(OLD_WARRIOR, DEEP_BASS, deepVoice)));
	}

	@Test
	void cast_enoughMatches_skipsLooserSearches() {
		// given
		var input = input(TARAS);
		givenBatch(input, Map.of(), Set.of());
		givenPlan(input, plan(5L, new VoiceSearchPlan.Search("old warrior", "male", "old", "")));
		var tenVoices = IntStream.range(0, 10)
				.mapToObj(index -> voice("lib-" + index, null, false))
				.toList();
		when(libraryClient.search(WARRIOR_SEARCH)).thenReturn(tenVoices);
		when(castingClient.choose(input, Map.of(5L, tenVoices)))
				.thenReturn(new ExtractionResponse<>(new VoiceChoices(List.of()), USAGE));

		// when
		caster.cast(BOOK_ID, List.of(TARAS_REQUEST));

		// then
		verify(libraryClient, never()).search(new VoiceSearch(null, "male", "old", null, 20));
	}

	@Test
	void cast_noSearchesPlanned_searchesByCharacterSex() {
		// given
		var input = input(TARAS);
		givenBatch(input, Map.of(), Set.of());
		givenPlan(input, new VoiceSearchPlan(List.of()));
		when(libraryClient.search(new VoiceSearch(null, "male", null, null, 20))).thenReturn(List.of());

		// when
		caster.cast(BOOK_ID, List.of(TARAS_REQUEST));

		// then
		verify(libraryClient).search(new VoiceSearch(null, "male", null, null, 20));
	}

	@Test
	void cast_noVoicesFound_returnsNothingWithoutChoosing() {
		// given
		var input = input(TARAS);
		givenBatch(input, Map.of(), Set.of());
		givenPlan(input, plan(5L, new VoiceSearchPlan.Search("old warrior", "male", "old", "")));
		when(libraryClient.search(WARRIOR_SEARCH)).thenReturn(List.of());
		when(libraryClient.search(new VoiceSearch(null, "male", "old", null, 20))).thenReturn(List.of());
		when(libraryClient.search(new VoiceSearch(null, "male", null, null, 20))).thenReturn(List.of());

		// when
		caster.cast(BOOK_ID, List.of(TARAS_REQUEST));

		// then
		verify(castingClient, never()).choose(any(), any());
	}

	@Test
	void cast_choiceNotACandidate_leavesCharacterUncast() {
		// given
		var input = input(TARAS);
		givenFoundOldWarrior(input);
		givenChoice(input, Map.of(5L, List.of(OLD_WARRIOR)), new VoiceChoices.Choice(5L, "invented", "Fits.", ""));

		// when
		var actual = caster.cast(BOOK_ID, List.of(TARAS_REQUEST));

		// then
		assertEquals(Map.of(), actual);
	}

	@Test
	void cast_sameVoiceChosenTwice_secondCharacterLeftUncast() {
		// given
		var input = input(TARAS, OSTAP);
		givenBatch(List.of(TARAS_REQUEST, OSTAP_REQUEST), input, Map.of(), Set.of());
		givenPlan(input, new VoiceSearchPlan(List.of(
				new VoiceSearchPlan.CharacterSearches(5L, List.of(new VoiceSearchPlan.Search("old warrior", "male",
						"old", ""))),
				new VoiceSearchPlan.CharacterSearches(6L, List.of(new VoiceSearchPlan.Search("old warrior", "male",
						"old", ""))))));
		when(libraryClient.search(WARRIOR_SEARCH)).thenReturn(List.of(OLD_WARRIOR));
		givenChoice(input, Map.of(5L, List.of(OLD_WARRIOR), 6L, List.of(OLD_WARRIOR)),
				new VoiceChoices.Choice(5L, "lib-1", "Fits.", ""), new VoiceChoices.Choice(6L, "lib-1", "Too.", ""));
		when(libraryClient.addToAccount(OLD_WARRIOR)).thenReturn("acc-1");

		// when
		var actual = caster.cast(BOOK_ID, List.of(TARAS_REQUEST, OSTAP_REQUEST));

		// then
		assertEquals(Map.of(5L, "acc-1"), actual);
	}

	@Test
	void cast_nothingToCast_neverCallsClaude() {
		// given
		givenBatch(input(), Map.of(), Set.of());

		// when
		caster.cast(BOOK_ID, List.of(TARAS_REQUEST));

		// then
		verify(castingClient, never()).planSearches(any());
	}

	@Test
	void cast_choiceRejected_neverAssigns() {
		// given
		var input = input(TARAS);
		givenFoundOldWarrior(input);
		givenChoice(input, Map.of(5L, List.of(OLD_WARRIOR)), new VoiceChoices.Choice(99L, "lib-1", "Fits.", ""));

		// when
		caster.cast(BOOK_ID, List.of(TARAS_REQUEST));

		// then
		verify(store, never()).assign(anyLong(), any());
	}

	private void givenFoundOldWarrior(VoiceCastingInput input) {
		givenBatch(input, Map.of(), Set.of());
		givenPlan(input, plan(5L, new VoiceSearchPlan.Search("old warrior", "male", "old", "")));
		when(libraryClient.search(WARRIOR_SEARCH)).thenReturn(List.of(OLD_WARRIOR));
	}

	private void givenBatch(VoiceCastingInput input, Map<Long, String> currentVoices, Set<String> usedByOthers) {
		givenBatch(List.of(TARAS_REQUEST), input, currentVoices, usedByOthers);
	}

	private void givenBatch(List<CastingRequest> requests, VoiceCastingInput input, Map<Long, String> currentVoices,
							Set<String> usedByOthers) {
		when(store.load(BOOK_ID, requests)).thenReturn(new CastingBatch(input, currentVoices, usedByOthers));
	}

	private void givenPlan(VoiceCastingInput input, VoiceSearchPlan plan) {
		when(castingClient.planSearches(input)).thenReturn(new ExtractionResponse<>(plan, USAGE));
	}

	private void givenChoice(VoiceCastingInput input, Map<Long, List<LibraryVoice>> candidates,
							 VoiceChoices.Choice... choices) {
		when(castingClient.choose(input, candidates))
				.thenReturn(new ExtractionResponse<>(new VoiceChoices(List.of(choices)), USAGE));
	}

	private static VoiceSearchPlan plan(long characterId, VoiceSearchPlan.Search search) {
		return new VoiceSearchPlan(List.of(new VoiceSearchPlan.CharacterSearches(characterId, List.of(search))));
	}

	private static VoiceCastingInput input(CastingSubject... subjects) {
		return new VoiceCastingInput("uk", null, List.of(subjects));
	}

	private static CastingSubject subject(Long id, CharacterSex sex) {
		return new CastingSubject(id, "Character " + id, List.of(), sex, List.of(), List.of(), List.of(), null);
	}

	private static LibraryVoice voice(String id, String description, boolean addedByUser) {
		return new LibraryVoice(id, "owner", "Voice " + id, description, "male", "old", null, "en", "deep", null,
				addedByUser);
	}
}
