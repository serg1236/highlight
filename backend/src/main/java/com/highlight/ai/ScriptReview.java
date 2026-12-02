package com.highlight.ai;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

import java.util.List;

/**
 * Structured output of the script review call.
 */
public record ScriptReview(
		@JsonPropertyDescription("Every place where the dialog does not read well, in panel order; empty when it does")
		List<Issue> issues) {

	public enum Severity {
		BREAK, MINOR
	}

	public record Issue(
			@JsonPropertyDescription("Number of the panel with the line that does not follow, from 1")
			int panel,
			@JsonPropertyDescription("BREAK when a reader cannot follow or misunderstands the conversation; MINOR "
									 + "otherwise")
			Severity severity,
			@JsonPropertyDescription("What does not follow, in English, one sentence")
			String problem,
			@JsonPropertyDescription("How to fix it, in English: which lines to drop, replace or add; quote the scene's "
									 + "lines exactly")
			String fix) {
	}

	/**
	 * Number of issues that break the conversation.
	 */
	public long breaks() {
		return issues.stream().filter(issue -> issue.severity() == Severity.BREAK).count();
	}
}
