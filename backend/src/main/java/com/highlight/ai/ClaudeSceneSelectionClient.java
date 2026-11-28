package com.highlight.ai;

import com.highlight.config.ComicProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Claude implementation of the scene selection, on the extraction model with structured outputs. The list is in
 * reading order, so requests about order ("first meeting", "last time") can be answered from it.
 */
@Component
@RequiredArgsConstructor
public class ClaudeSceneSelectionClient implements SceneSelectionClient {

	static final String SELECTION_PROMPT = """
			You pick the scene of a novel that a reader's request means. You get the request and the book's scenes \
			in reading order, one per line: number, location, time of day, the characters present (a * marks those \
			who speak) and a summary.

			- Choose the one scene that best matches the request. Use the reading order for requests about order, \
			such as "first meeting", "the last time" or "after the ball".
			- When the request is about a conversation, prefer a scene where those characters speak.
			- matched is false only when no scene fits at all; then sceneIndex is 0.
			- List up to 2 other scenes that could also be meant in alternatives, best first; never repeat the chosen \
			scene.
			- Write reasons in English.
			""";

	private final ClaudeStructuredCaller caller;

	private final ComicProperties properties;

	@Override
	public ExtractionResponse<SceneSelection> select(String request, List<SceneOption> scenes) {
		var userMessage = "Request: " + request + "\n\nScenes:\n" + scenes.stream()
				.map(ClaudeSceneSelectionClient::line)
				.collect(Collectors.joining("\n"));
		return caller.call(SELECTION_PROMPT, userMessage, SceneSelection.class, properties.selectionEffort());
	}

	private static String line(SceneOption scene) {
		var characters = scene.characters().stream()
				.map(name -> scene.speakers().contains(name) ? name + "*" : name)
				.collect(Collectors.joining(", "));
		return "#" + scene.sceneIndex()
			   + " | " + (scene.location() == null ? "unknown place" : scene.location())
			   + " | " + scene.timeOfDay()
			   + " | " + (characters.isEmpty() ? "nobody named" : characters)
			   + " | " + scene.summary();
	}
}
