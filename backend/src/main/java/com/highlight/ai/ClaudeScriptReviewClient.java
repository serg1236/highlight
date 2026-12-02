package com.highlight.ai;

import com.highlight.config.ComicProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Claude implementation of the script review, on the script review model with structured outputs and server-side
 * refusal fallbacks, because a scene may contain violence or romance the safety classifiers decline.
 */
@Component
@RequiredArgsConstructor
public class ClaudeScriptReviewClient implements ScriptReviewClient {

	static final String REVIEW_PROMPT = """
			You check that the dialog of a short comic, adapted from one scene of a novel, reads as a conversation. You \
			get the comic panel by panel between <comic> tags, the scene text between <scene> tags, the reader's \
			request and the number of panels.

			Read the comic first, as someone who has never read the book and sees only its pictures and dialog. Then \
			use the scene to see what the comic left out. Lines in (parentheses) are notes of a program about where \
			a dialog line stands in the scene: use them as hints, they can be wrong for short or shortened lines.

			Report an issue for:
			- a question left without its answer, although the scene answers it and the comic goes on to another topic;
			- a reply or reaction without the line it responds to;
			- two lines from distant parts of the scene that read as if one answered the other;
			- "it", "she", "there" or a similar word whose meaning neither the dialog nor a picture shows;
			- a line by the wrong speaker, out of the scene's order, or with words the scene does not have;
			- narration, such as "he said", inside a line.

			- severity: BREAK when the reader cannot follow the conversation or takes it the wrong way; MINOR otherwise.
			- fix: the smallest change that helps: which lines to drop, replace or add, quoting the scene's lines \
			exactly. Keep to the number of panels and at most 2 lines per panel, so adding a line usually means dropping \
			another. When two exchanges do not fit, keep the one the request asks for, or else the more dramatic one.
			- Leaving out parts of the scene is no issue when the rest reads well. Do not judge the choice of moments, \
			the pictures, the camera or the style.
			- Return an empty list when the dialog reads well.
			""";

	private final ClaudeStructuredCaller caller;

	private final ComicProperties properties;

	@Override
	public ExtractionResponse<ScriptReview> review(ScriptReviewInput input) {
		var settings = properties.scriptReview();
		var response = caller.callWithRefusalFallback(settings.model(), REVIEW_PROMPT, userMessage(input),
				ScriptReview.class, settings.effort());
		if (response.result().issues() == null) {
			throw new ExtractionException("Model returned a script review without issues");
		}
		return response;
	}

	private static String userMessage(ScriptReviewInput input) {
		var request = input.request();
		return "Request: " + (request == null || request.isBlank() ? "none" : request)
			   + "\nPanels: " + (input.panelCount() == null ? "chosen by the script, 2-10" : input.panelCount())
			   + "\n\n<comic>\n" + input.transcript() + "\n</comic>"
			   + "\n<scene>\n" + input.scene() + "\n</scene>";
	}
}
