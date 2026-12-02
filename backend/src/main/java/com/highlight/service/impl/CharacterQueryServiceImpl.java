package com.highlight.service.impl;

import com.highlight.dto.CharacterDto;
import com.highlight.dto.CharacterStateDto;
import com.highlight.dto.ObservationDto;
import com.highlight.entity.*;
import com.highlight.exception.ResourceNotFoundException;
import com.highlight.repository.BookCharacterRepository;
import com.highlight.repository.BookRepository;
import com.highlight.repository.BookSceneRepository;
import com.highlight.repository.CharacterPortraitRepository;
import com.highlight.service.CharacterQueryService;
import com.highlight.service.support.CharacterStates;
import com.highlight.service.support.SceneBoundaries;
import com.highlight.voice.service.support.CharacterVoices;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CharacterQueryServiceImpl implements CharacterQueryService {

	private final BookRepository bookRepository;

	private final BookCharacterRepository characterRepository;

	private final CharacterPortraitRepository portraitRepository;

	private final BookSceneRepository sceneRepository;

	@Override
	public List<CharacterDto> getCharacters(Long bookId) {
		if (!bookRepository.existsById(bookId)) {
			throw new ResourceNotFoundException("Book " + bookId + " not found");
		}
		var portraitIds = basePortraitIds(bookId);
		return characterRepository.findAllByBookIdOrderByFirstOffsetAscIdAsc(bookId).stream()
				.map(character -> toDto(character, portraitIds.get(character.getId())))
				.toList();
	}

	/**
	 * For each kind and category, the observation with the greatest start offset not after {@code offset} wins.
	 * Observations whose quote could not be located have no offset and are ignored, and a temporary observation
	 * no longer counts after the end of its scene.
	 */
	@Override
	public CharacterStateDto getStateAt(Long characterId, int offset) {
		var character = characterRepository.findById(characterId)
				.orElseThrow(() -> new ResourceNotFoundException("Character " + characterId + " not found"));
		var scenes = SceneBoundaries.of(sceneRepository.findAllByBookIdOrderBySceneIndex(character.getBookId()));
		var latest = CharacterStates.latestAt(character.getObservations(), scenes, offset);
		return CharacterStateDto.builder()
				.characterId(character.getId())
				.canonicalName(character.getCanonicalName())
				.sex(character.getSex())
				.offset(offset)
				.appearance(ofKind(latest, ObservationKind.APPEARANCE))
				.clothing(ofKind(latest, ObservationKind.CLOTHING))
				.role(ofKind(latest, ObservationKind.ROLE))
				.build();
	}

	/**
	 * Character id to the id of the highest READY version of their base portrait.
	 */
	private Map<Long, Long> basePortraitIds(Long bookId) {
		return portraitRepository.findAllByBookIdAndStoryOffsetAndStatus(bookId, 0, PortraitStatus.READY).stream()
				.collect(Collectors.toMap(CharacterPortrait::getCharacterId, portrait -> portrait,
						(first, second) -> second.getVersion() > first.getVersion() ? second : first))
				.values().stream()
				.collect(Collectors.toMap(CharacterPortrait::getCharacterId, CharacterPortrait::getId));
	}

	private static List<ObservationDto> ofKind(Map<ObservationCategory, CharacterObservation> latest,
											   ObservationKind kind) {
		return latest.values().stream()
				.filter(observation -> observation.getKind() == kind)
				.sorted(Comparator.comparing(CharacterObservation::getCategory))
				.map(CharacterQueryServiceImpl::toDto)
				.toList();
	}

	private static CharacterDto toDto(BookCharacter character, Long portraitId) {
		return CharacterDto.builder()
				.id(character.getId())
				.canonicalName(character.getCanonicalName())
				.sex(character.getSex())
				.firstOffset(character.getFirstOffset())
				.aliases(character.getAliases().stream().map(CharacterAlias::getAlias).toList())
				.portraitId(portraitId)
				.observations(character.getObservations().stream()
						.sorted(Comparator.comparing(CharacterObservation::getStartOffset,
								Comparator.nullsLast(Comparator.naturalOrder())))
						.map(CharacterQueryServiceImpl::toDto)
						.toList())
				.voice(CharacterVoices.toDto(character))
				.build();
	}

	private static ObservationDto toDto(CharacterObservation observation) {
		return ObservationDto.builder()
				.id(observation.getId())
				.kind(observation.getKind())
				.category(observation.getCategory())
				.description(observation.getDescription())
				.quote(observation.getQuote())
				.startOffset(observation.getStartOffset())
				.endOffset(observation.getEndOffset())
				.chapterId(observation.getChapterId())
				.explicitChange(observation.isExplicitChange())
				.inferred(observation.isInferred())
				.temporary(observation.isTemporary())
				.build();
	}
}
