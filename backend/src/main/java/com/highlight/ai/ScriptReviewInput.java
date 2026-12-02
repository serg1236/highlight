package com.highlight.ai;

/**
 * Everything the script review sees.
 *
 * @param request    the reader's request; null when only a scene was asked for
 * @param panelCount the requested number of panels; null when the script chose it
 * @param transcript the comic as its reader meets it, panel by panel, with notes about where the lines come from
 * @param scene      text of the scene the comic adapts
 */
public record ScriptReviewInput(String request, Integer panelCount, String transcript, String scene) {
}
