package com.highlight.ai;

import com.highlight.ai.ComicScriptInput.CastMember;
import com.highlight.config.ComicProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Claude implementation of the comic script, on the script model with structured outputs and server-side refusal
 * fallbacks, because novels often contain violence or romance that safety classifiers may decline.
 */
@Component
@RequiredArgsConstructor
public class ClaudeComicScriptClient implements ComicScriptClient {

	static final int MIN_PANELS = 2;

	static final int MAX_PANELS = 10;

	static final String SCRIPT_PROMPT = """
			You adapt one scene of a novel into a short comic. You get the scene text between <scene> tags, a little \
			text before and after it for context only, the location, the time of day, the book's setting, the cast \
			with the looks of their reference images, and possibly the reader's request and the number of panels.

			Panels
			- Write exactly the requested number of panels. Without a number, choose 2 to 10 to fit the scene, about \
			one panel per key moment.
			- When the request names a part of the scene, adapt only that part. Never adapt the context text.
			- Keep the key dialog lines, so the panels still read as a conversation in the scene's order. Drop lines \
			that are not needed. To shorten a long speech, quote only its most important whole sentence.
			- quote holds only the words the character says aloud, taken from the scene text in the book's language. \
			Never reword, translate, summarize or invent the spoken words.
			- Leave out all narration: speech tags such as "he said" or "Scrooge demanded", and actions or \
			descriptions, whether they come before, between or after the spoken words. Leave out the quotation marks \
			that open and close the speech.
			- When narration interrupts one speech, join its spoken parts into one line and keep their punctuation: \
			from "The hour itself," said Scrooge triumphantly, "and nothing else!" the quote is: The hour itself, and \
			nothing else! Never split one speech into two lines.
			- Keep quotation marks that belong to the speech itself, such as a character quoting someone else.
			- At most 2 dialog lines per panel. speaker is the cast name of who says the line; when the text does not \
			say, infer it from the turn order.
			- Vary the camera: open with an ESTABLISHING or WIDE shot, use CLOSE_UP for emotional beats and \
			OVER_THE_SHOULDER for exchanges. Choose WIDE or LANDSCAPE aspect for establishing and group shots, \
			PORTRAIT or SQUARE for close-ups.
			- characters: the named cast members visible in the panel, at most 3, by their cast names. A speaker is \
			usually visible. pose: their action, pose, expression and gaze. looks stays empty for the cast and the \
			other characters; for anyone else named in the text, describe their apparent age, build, hair and \
			clothing from the text or plausibly for the setting, identically in every panel.
			- composition: concrete and visual: who stands where, what they do, camera angle, light. Refer to the \
			visible characters only as [A], [B] and [C], in the order of characters. Describe only what is seen. \
			Never describe how [A], [B] or [C] look or what they wear: their looks come from reference images.
			- Describe a prop by its shape, size and material, not by a rare or period name: "a tall cone-shaped \
			metal candle snuffer", not "an extinguisher cap".
			- extras: unnamed people in the panel, such as servants or a crowd; empty when there are none.
			- sourceQuote: one sentence of the scene text that the panel shows, copied character for character.
			- cameraFacing: the wall or side the camera looks at, named as in roomLayout. The establishing view \
			faces the back wall; a reverse shot faces the front wall.

			Continuity
			- cast: one entry for every cast member visible in any panel, the same for the whole scene.
			- outfit: what they wear in this scene. Follow the scene text, then common sense for the situation even \
			when it contradicts the reference looks: in bed or just risen means nightclothes, at home means no hat or \
			outdoor coat, bare feet stay bare. Invent plausible clothes for the period when the text does not say.
			- features: the distinctive visible features the scene text states, such as a light shining from the \
			head, a child's size, bare feet or long white hair. When bodyDiffers, describe the whole look: apparent \
			age, build, face, hair and skin.
			- props: what they carry, by shape, size and material.
			- differsFromReference: true when outfit, features or props differ from the reference looks or the cast \
			gives no looks. bodyDiffers: true when the scene gives them another body, age or proportions than the \
			reference looks, such as a child where the reference shows an adult.
			- roomLayout: up to 8 fixed objects of the location and where they are, seen from the establishing \
			view: "window: left wall", "four-poster bed: back wall, centre", "fireplace: right wall". Use back wall, \
			left wall, right wall and front wall (behind the establishing camera); outdoors use ahead, left, right \
			and behind. Every panel keeps every object where the layout puts it.

			Background
			- backgroundDescription: the location with nobody in it: architecture, furniture, objects, light for the \
			time of day, weather.

			Write every field except quote and sourceQuote in English. Never write a name of a person, the book's \
			title or a real person in composition, pose, extras, backgroundDescription, roomLayout, outfit, features \
			or props.
			""";

	private static final String NONE = "none";

	private final ClaudeStructuredCaller caller;

	private final ComicProperties properties;

	@Override
	public ExtractionResponse<ComicScript> write(ComicScriptInput input) {
		var response = caller.callWithRefusalFallback(properties.scriptModel(), SCRIPT_PROMPT, userMessage(input),
				ComicScript.class, properties.scriptEffort());
		validate(response.result(), input.panelCount());
		return response;
	}

	@Override
	public String model() {
		return properties.scriptModel();
	}

	private static String userMessage(ComicScriptInput input) {
		return "Panels: " + (input.panelCount() == null ? "choose 2-10" : input.panelCount())
			   + "\nRequest: " + valueOr(input.request(), NONE)
			   + "\nLocation: " + valueOr(input.location(), "unknown")
			   + (isBlank(input.locationDescription()) ? "" : " - " + input.locationDescription())
			   + "\nTime of day: " + input.timeOfDay()
			   + "\nSetting: " + valueOr(input.setting(), "unknown")
			   + "\n\nCast:\n" + cast(input.cast())
			   + "\n\nOther characters of the book:\n" + PromptFormat.roster(input.otherCharacters())
			   + "\n\n<context_before>\n" + input.before() + "\n</context_before>"
			   + "\n<scene>\n" + input.scene() + "\n</scene>"
			   + "\n<context_after>\n" + input.after() + "\n</context_after>";
	}

	private static String cast(List<CastMember> cast) {
		return PromptFormat.bullets(cast.stream()
				.map(member -> member.name()
							   + (member.aliases().isEmpty() ? "" : " (also: " + String.join(", ", member.aliases()) + ")")
							   + ", " + member.sex()
							   + (member.speaks() ? ", speaks" : "")
							   + (isBlank(member.looks()) ? "" : "; reference looks: " + member.looks().strip()))
				.toList());
	}

	private static void validate(ComicScript script, Integer panelCount) {
		if (isBlank(script.backgroundDescription())) {
			throw new ExtractionException("Model returned an empty backgroundDescription");
		}
		var panels = script.panels() == null ? 0 : script.panels().size();
		var valid = panelCount == null ? panels >= MIN_PANELS && panels <= MAX_PANELS : panels == panelCount;
		if (!valid) {
			throw new ExtractionException("Model returned " + panels + " panels; expected "
										  + (panelCount == null ? MIN_PANELS + "-" + MAX_PANELS : panelCount));
		}
	}

	private static String valueOr(String value, String fallback) {
		return isBlank(value) ? fallback : value;
	}

	private static boolean isBlank(String value) {
		return value == null || value.isBlank();
	}
}
