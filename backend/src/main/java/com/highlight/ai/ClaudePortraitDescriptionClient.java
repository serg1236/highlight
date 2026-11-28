package com.highlight.ai;

import com.highlight.ai.PortraitDescriptionInput.SettingSummary;
import com.highlight.ai.PortraitDescriptionInput.Trait;
import com.highlight.config.AnthropicProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Claude implementation of the portrait description, using structured outputs and the scene effort. A blank
 * description is rejected, so the image model is never asked to draw an undescribed character.
 */
@Component
@RequiredArgsConstructor
public class ClaudePortraitDescriptionClient implements PortraitDescriptionClient {

	static final String DESCRIPTION_PROMPT = """
			You describe one character of a novel for an image model that draws a character reference image. \
			You get the character's sex, the observations the book makes about their appearance, clothing and \
			role, and the book's setting.

			- Use every observation not marked (later) and never contradict one.
			- An observation marked (later) is stated only later in the story and is not true yet at the point \
			drawn. Take from it only lasting traits: hair, eyes, skin, build, height, age, permanent scars or \
			tattoos. Ignore it when it is a temporary state, such as an injury, bruise, swelling, blood, dirt, or \
			wet, stained or torn clothes. Later clothing is only a hint of the character's usual style.
			- Dress the character in one coherent outfit. Never layer garments that replace each other, such as \
			shorts over trousers or two pairs of shoes; when clothing observations conflict, a current one wins \
			over a later one, otherwise keep one of them.
			- Fill in missing details (age, build, hair, clothing pieces, colours) so they fit the sex, role, \
			period, region and clothing norms. List every filled-in detail in inventedTraits.
			- When there are no appearance observations, assume an appearance typical of the occupation, social \
			class and clothing (apparent age, build, grooming, hairstyle) and list it in inventedTraits.
			- visualDescription is never empty, even when every observation list is empty.
			- visualDescription: at most 80 words of English, concrete and visual: apparent age, build, face, \
			hair, eyes, skin, then clothing from head to feet with colours and materials.
			- Never write a name of any person, the book's title or author, or a real person. No plot, art style, \
			background or pose.
			""";

	private static final String UNKNOWN = "unknown";

	private final ClaudeStructuredCaller caller;

	private final AnthropicProperties properties;

	@Override
	public ExtractionResponse<PortraitDescription> describe(PortraitDescriptionInput input) {
		var userMessage = "Sex: " + input.sex()
						  + "\n\nAppearance:\n" + traits(input.appearance())
						  + "\n\nClothing:\n" + traits(input.clothing())
						  + "\n\nRole:\n" + traits(input.role())
						  + "\n\nSetting:\n" + setting(input.setting());
		var response = caller.call(DESCRIPTION_PROMPT, userMessage, PortraitDescription.class,
				properties.effort().scene());
		var description = response.result().visualDescription();
		if (description == null || description.isBlank()) {
			throw new ExtractionException("Model returned an empty visualDescription");
		}
		return response;
	}

	private static String traits(List<Trait> traits) {
		return PromptFormat.bullets(traits.stream()
				.map(trait -> "[" + trait.category() + "] " + trait.description()
							  + (trait.inferred() ? " (implied)" : "")
							  + (trait.later() ? " (later)" : ""))
				.toList());
	}

	private static String setting(SettingSummary setting) {
		if (setting == null) {
			return UNKNOWN;
		}
		return "realism: " + setting.realism()
			   + "\nperiod: " + valueOrUnknown(setting.period())
			   + "\nregion: " + valueOrUnknown(setting.region())
			   + "\nclothing norms: " + valueOrUnknown(setting.clothingNorms())
			   + "\nsummary: " + valueOrUnknown(setting.promptLine());
	}

	private static String valueOrUnknown(String value) {
		return value == null || value.isBlank() ? UNKNOWN : value;
	}
}
