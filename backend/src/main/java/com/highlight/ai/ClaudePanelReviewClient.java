package com.highlight.ai;

import com.highlight.ai.ClaudeStructuredCaller.CaptionedImage;
import com.highlight.config.ComicProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.stream.Collectors;

/**
 * Claude implementation of the panel review, on the review model with vision, structured outputs and server-side
 * refusal fallbacks, because a panel may show violence the safety classifiers decline.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ClaudePanelReviewClient implements PanelReviewClient {

	static final String REVIEW_PROMPT = """
			You review one drawn comic panel. Image 1 is the panel; the other images are the references it was drawn \
			from, as their captions say. You get a checklist of what the panel must show.

			- Answer every checklist item exactly once, in order, with its id. First write the comparison, then judge \
			pass from it. Judge only what is visible: what the shot crops, hides or shows from behind passes.
			- Person items with a reference image: the image decides, and a description never excuses a difference \
			from it. For a face compare face shape, apparent age, hair (colour, length, style, hairline), facial hair \
			and build one by one; for an outfit compare every garment and its colour. A panel may fit the description \
			and still show another person. Expression, pose, angle, lighting and size in the frame are no differences.
			- A fault counts once: report it under the item it fits best and pass the others.
			- severity of a failed item (MINOR when it passes):
			  - people: CRITICAL for a wrong, missing or extra person.
			  - face: CRITICAL when a reader would take them for another person or another age (another face shape, \
			hair or build; facial hair added or gone); MAJOR when clearly the same person with one lasting trait off; \
			MINOR for a slight drift.
			  - outfit: CRITICAL for another garment or a clearly different colour; MAJOR for a part missing, added or \
			redesigned; MINOR for a shade, pattern or stain.
			  - look: a person without a reference image; as for face and outfit, against the description.
			  - details: MAJOR for a missing prop the action needs or a missing feature that changes the whole figure; \
			MINOR for any other prop or a small mark, e.g. a stain, a plaster or a scar.
			  - action: MAJOR for a wrong action or pose; MINOR for a nuance of it.
			  - room: MAJOR for an object on the wrong wall; MINOR for one left out.
			  - text: CRITICAL for any text or letters.
			  - frame: CRITICAL for a border, frame or plain band.
			  - anatomy: CRITICAL for a malformed face, hand or body.
			- Examples:
			  - Reference: round face, full beard, blue coat with brass buttons. Panel: narrow face, clean-shaven, \
			plain blue coat. face: fail, CRITICAL, "narrow face without the beard"; outfit: fail, MAJOR, "no brass \
			buttons".
			  - Reference: young woman, long red braid, green dress. Panel: the same face and red braid, laughing, a \
			slightly darker green dress. face: pass; outfit: fail, MINOR, "darker green".
			  - Reference: black boots. Panel: cropped at the waist. outfit: pass, boots not visible.
			- note: what is wrong, in a few words.
			- heads: for every person with a reference image whose face the panel shows, from the front to the side, \
			two tight boxes in pixels around the head from hair to chin: one in image 1 and one in that person's reference image. \
			None for a person whose face is hidden or seen from behind, and none in other images.
			- repair: when the most important failure can be fixed by editing the image (clothing, a prop, a feature, \
			removing text, a frame, an object or an extra person), one instruction for that edit, naming what to \
			change and into what, without image numbers. Empty when nothing failed or the panel must be drawn again: \
			wrong people, a critical face failure, wrong action or composition, or several critical failures.
			""";

	private final ClaudeStructuredCaller caller;

	private final ComicProperties properties;

	@Override
	public ExtractionResponse<PanelReview> review(PanelReviewInput input) {
		var images = new ArrayList<CaptionedImage>();
		images.add(sized(input.panel()));
		input.references().forEach(reference -> images.add(sized(reference)));
		var review = properties.review();
		var response = caller.callWithImages(review.model(), REVIEW_PROMPT, images, checklist(input),
				PanelReview.class, review.effort());
		validate(response.result(), input);
		return response;
	}

	/**
	 * The image with its pixel size in the caption, for the head boxes; unchanged when it cannot be decoded.
	 */
	private static CaptionedImage sized(CaptionedImage image) {
		try {
			var decoded = ImageIO.read(new ByteArrayInputStream(image.bytes()));
			return decoded == null ? image : new CaptionedImage(image.caption() + " " + decoded.getWidth() + " x "
																+ decoded.getHeight() + " pixels.", image.bytes(), image.mimeType());
		} catch (IOException e) {
			log.warn("Review image could not be decoded; sent without its size: caption={}", image.caption(), e);
			return image;
		}
	}

	private static String checklist(PanelReviewInput input) {
		return "Checklist:\n" + input.checklist().stream()
				.map(item -> "- " + item.id() + ": " + item.text())
				.collect(Collectors.joining("\n"));
	}

	/**
	 * Every checklist item must be answered once: the score counts failed checks, so a missing one would pass.
	 */
	private static void validate(PanelReview review, PanelReviewInput input) {
		if (review.checks() == null || review.checks().isEmpty()) {
			throw new ExtractionException("Model returned a panel review without checks");
		}
		var expected = input.checklist().stream().map(PanelReviewInput.ChecklistItem::id).sorted().toList();
		var answered = review.checks().stream().map(PanelReview.Check::id).sorted().toList();
		if (!expected.equals(answered)) {
			throw new ExtractionException("Model returned a panel review of " + answered + " instead of " + expected);
		}
	}
}
