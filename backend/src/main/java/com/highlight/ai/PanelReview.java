package com.highlight.ai;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

import java.util.List;

/**
 * Structured output of a panel review: a verdict per checklist item and one fix by editing. The score is not the
 * model's: it is computed from the failed items, so the same findings always score the same.
 */
public record PanelReview(
		@JsonPropertyDescription("One verdict per checklist item, in the checklist's order")
		List<Check> checks,
		@JsonPropertyDescription("One concrete instruction that fixes the most important failed item by editing the "
								 + "image, e.g. 'Replace the man's long dark coat with a white nightshirt'; empty when "
								 + "nothing failed or the panel must be drawn again")
		String repair) {

	private static final int MAX_SCORE = 100;

	/**
	 * The model writes the comparison before the verdict, so it looks before it judges. The SDK sends the fields in
	 * alphabetical order, whatever the order here; a renamed field must keep the comparison first.
	 */
	public record Check(
			@JsonPropertyDescription("The checklist item's id")
			String id,
			@JsonPropertyDescription("What the item or its reference image shows, then what the panel shows, trait by "
									 + "trait for a face, outfit or look; a few words for other items")
			String comparison,
			@JsonPropertyDescription("Whether the panel shows the item, judged from the comparison")
			boolean pass,
			@JsonPropertyDescription("How bad the failure is; MINOR when the item passes")
			Severity severity,
			@JsonPropertyDescription("What is wrong, in a few words; empty when the item passes")
			String note) {
	}

	/**
	 * How bad a failed check is, with the points it takes off the score.
	 */
	public enum Severity {
		CRITICAL(50),
		MAJOR(25),
		MINOR(5);

		private final int penalty;

		Severity(int penalty) {
			this.penalty = penalty;
		}
	}

	/**
	 * Whether a check failed with a critical severity.
	 */
	public boolean hasCriticalFailure() {
		return checks != null && checks.stream().anyMatch(check -> !check.pass() && check.severity() == Severity.CRITICAL);
	}

	/**
	 * The points of every failed check; may exceed 100, so it also ranks drawings that all score 0.
	 */
	public int penalty() {
		return checks == null ? 0 : checks.stream()
				.filter(check -> !check.pass())
				.mapToInt(check -> check.severity().penalty)
				.sum();
	}

	/**
	 * 100 less the penalty, at least 0.
	 */
	public int score() {
		return Math.max(0, MAX_SCORE - penalty());
	}
}
