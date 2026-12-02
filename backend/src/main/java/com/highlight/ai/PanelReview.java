package com.highlight.ai;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

import java.util.List;

/**
 * Structured output of a panel review: a verdict per checklist item, where the heads are and one fix by editing. The
 * score is not the model's: it is computed from the failed items, so the same findings always score the same.
 */
public record PanelReview(
		@JsonPropertyDescription("One verdict per checklist item, in the checklist's order")
		List<Check> checks,
		@JsonPropertyDescription("The heads of the people who have a reference image: for each, one in the panel and one "
								 + "in their reference image")
		List<Head> heads,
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
	 * A box around a head, in pixels of its image from the top left corner. The model answers in pixels even when asked
	 * for another unit.
	 */
	public record Head(
			@JsonPropertyDescription("Letter of the person, e.g. A")
			String person,
			@JsonPropertyDescription("Number of the image the head is in: 1 for the panel, else the person's reference")
			int image,
			@JsonPropertyDescription("Left edge in pixels of that image")
			int left,
			@JsonPropertyDescription("Top edge, the top of the hair, in pixels")
			int top,
			@JsonPropertyDescription("Right edge in pixels")
			int right,
			@JsonPropertyDescription("Bottom edge, the chin, in pixels")
			int bottom) {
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
	 * This review with the given failures in place of its own checks of the same ids, where those are less severe. A
	 * changed face cannot be edited right, so any such failure removes the repair and the panel is drawn again.
	 */
	public PanelReview withFailures(List<Check> failures) {
		if (failures.isEmpty()) {
			return this;
		}
		var merged = checks.stream()
				.map(check -> failures.stream()
						.filter(failure -> failure.id().equals(check.id()) && penaltyOf(failure) > penaltyOf(check))
						.findFirst()
						.orElse(check))
				.toList();
		return new PanelReview(merged, heads, "");
	}

	private static int penaltyOf(Check check) {
		return check.pass() ? 0 : check.severity().penalty;
	}

	/**
	 * The points of every failed check; may exceed 100, so it also ranks drawings that all score 0.
	 */
	public int penalty() {
		return checks == null ? 0 : checks.stream()
				.mapToInt(PanelReview::penaltyOf)
				.sum();
	}

	/**
	 * 100 less the penalty, at least 0.
	 */
	public int score() {
		return Math.max(0, MAX_SCORE - penalty());
	}
}
