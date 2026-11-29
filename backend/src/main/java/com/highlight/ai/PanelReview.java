package com.highlight.ai;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

import java.util.List;

/**
 * Structured output of a panel review: a verdict per checklist item, an overall score and one fix by editing.
 */
public record PanelReview(
		@JsonPropertyDescription("One verdict per checklist item, in the checklist's order")
		List<Check> checks,
		@JsonPropertyDescription("Overall match of the panel to the checklist, 0 to 100: 90 or more when every item "
								 + "passes, below 60 when a critical item fails")
		int score,
		@JsonPropertyDescription("One concrete instruction that fixes the most important failed item by editing the "
								 + "image, e.g. 'Replace the man's long dark coat with a white nightshirt'; empty when "
								 + "nothing failed or the panel must be drawn again")
		String repair) {

	public record Check(
			@JsonPropertyDescription("The checklist item's id")
			String id,
			boolean pass,
			@JsonPropertyDescription("How bad the failure is; MINOR when the item passes")
			Severity severity,
			@JsonPropertyDescription("What is wrong, in a few words; empty when the item passes")
			String note) {
	}

	public enum Severity {
		CRITICAL,
		MAJOR,
		MINOR
	}

	/**
	 * Whether a check failed with a critical severity.
	 */
	public boolean hasCriticalFailure() {
		return checks != null && checks.stream().anyMatch(check -> !check.pass() && check.severity() == Severity.CRITICAL);
	}
}
