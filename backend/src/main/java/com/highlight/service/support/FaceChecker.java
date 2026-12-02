package com.highlight.service.support;

import com.highlight.ai.ClaudeStructuredCaller.CaptionedImage;
import com.highlight.ai.ExtractionResponse;
import com.highlight.ai.FaceReview;
import com.highlight.ai.FaceReviewClient;
import com.highlight.ai.ImageGenerationClient.SourceImage;
import com.highlight.ai.PanelReview;
import com.highlight.ai.PanelReview.Check;
import com.highlight.ai.PanelReview.Head;
import com.highlight.ai.PanelReview.Severity;
import com.highlight.ai.TokenUsage;
import com.highlight.service.support.ComicPrompts.Figure;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Compares the face of every person of a panel with their reference image, close-up, at the heads the panel review
 * found. A face that cannot be compared (no reference, no head found, too small) is skipped and noted, so the panel
 * review's own verdict on it stands.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FaceChecker {

	/**
	 * Number of the panel among the review's images; the drawing's reference n is the review's image n + 1.
	 */
	private static final int PANEL_IMAGE = 1;

	private final FaceReviewClient faceReviewClient;

	/**
	 * @param failures one failed check per changed face
	 * @param notes    one line per person, for the attempt's record
	 * @param usages   tokens of every face review
	 */
	public record Faces(List<Check> failures, List<String> notes, List<TokenUsage> usages) {
	}

	/**
	 * @param panel      the drawn panel
	 * @param references the images it was drawn from, numbered from 1 in {@code figures}
	 */
	public Faces check(SourceImage panel, List<SourceImage> references, List<Figure> figures, PanelReview review,
					   String target) {
		var failures = new ArrayList<Check>();
		var notes = new ArrayList<String>();
		var usages = new ArrayList<TokenUsage>();
		for (var figure : figures) {
			var id = ComicPrompts.faceItemId(figure);
			try {
				var skipped = skipReason(figure);
				var drawn = skipped == null ? head(review, figure, PANEL_IMAGE, panel) : Optional.<byte[]>empty();
				var reference = drawn.isEmpty() ? Optional.<byte[]>empty() : head(review, figure,
						figure.referenceImage() + 1, references.get(figure.referenceImage() - 1));
				if (reference.isEmpty()) {
					notes.add(id + " close-up: SKIPPED - " + (skipped != null ? skipped
							: "no usable head in the " + (drawn.isEmpty() ? "panel" : "reference")));
					continue;
				}
				var response = compare(reference.get(), drawn.get());
				usages.add(response.usage());
				var differences = String.join(", ", response.result().differences());
				if (response.result().verdict() == FaceReview.Verdict.UNCLEAR) {
					notes.add(id + " close-up: SKIPPED - no face in a close-up");
					continue;
				}
				notes.add(id + " close-up: " + response.result().verdict()
						  + (differences.isEmpty() ? "" : " - " + differences));
				severity(response.result().verdict()).ifPresent(severity -> failures.add(new Check(id,
						"close-ups of both heads", false, severity,
						differences.isEmpty() ? "another face than the reference" : differences)));
			} catch (RuntimeException e) {
				log.warn("Face review failed; face not compared: {}, item={}", target, id, e);
				notes.add(id + " close-up: SKIPPED - the face review failed");
			}
		}
		log.info("Panel faces compared: {}, {}", target, notes);
		return new Faces(failures, notes, usages);
	}

	/**
	 * Why a person's face cannot be compared; null when it can. A portrait is no reference for someone whose look in
	 * the scene has other features, which may change the face.
	 */
	private static String skipReason(Figure figure) {
		if (figure.referenceImage() == null) {
			return "no reference image";
		}
		var look = figure.sceneLook();
		return !figure.sceneReference() && look != null && look.hasFeatures() ? "other features than the portrait" : null;
	}

	private static Optional<byte[]> head(PanelReview review, Figure figure, int image, SourceImage source) {
		return review.heads() == null ? Optional.empty() : review.heads().stream()
				.filter(head -> head.image() == image && figure.label().equals(head.person()))
				.findFirst()
				.flatMap(head -> HeadCropper.crop(source.bytes(), head));
	}

	private ExtractionResponse<FaceReview> compare(byte[] reference, byte[] drawn) {
		return faceReviewClient.review(
				new CaptionedImage("Image 1: the reference head.", reference, HeadCropper.MIME_TYPE),
				new CaptionedImage("Image 2: the panel's head.", drawn, HeadCropper.MIME_TYPE));
	}

	private static Optional<Severity> severity(FaceReview.Verdict verdict) {
		return switch (verdict) {
			case SAME, UNCLEAR -> Optional.empty();
			case DRIFTED -> Optional.of(Severity.MAJOR);
			case DIFFERENT -> Optional.of(Severity.CRITICAL);
		};
	}
}
