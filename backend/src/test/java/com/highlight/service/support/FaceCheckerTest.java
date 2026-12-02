package com.highlight.service.support;

import com.highlight.ai.ClaudeStructuredCaller.CaptionedImage;
import com.highlight.ai.ExtractionException;
import com.highlight.ai.ExtractionResponse;
import com.highlight.ai.FaceReview;
import com.highlight.ai.FaceReview.Verdict;
import com.highlight.ai.FaceReviewClient;
import com.highlight.ai.ImageGenerationClient.SourceImage;
import com.highlight.ai.PanelReview;
import com.highlight.ai.PanelReview.Check;
import com.highlight.ai.PanelReview.Head;
import com.highlight.ai.PanelReview.Severity;
import com.highlight.ai.TokenUsage;
import com.highlight.service.support.ComicPrompts.Figure;
import com.highlight.service.support.ComicPrompts.SceneLook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FaceCheckerTest {

	private static final String TARGET = "comicId=100, panel=0";

	private static final String ITEM = "person-A-face";

	private static final TokenUsage USAGE = new TokenUsage(1600, 100);

	private static final Head PANEL_HEAD = new Head("A", 1, 700, 200, 800, 350);

	private static final Head REFERENCE_HEAD = new Head("A", 3, 300, 100, 400, 250);

	private static final SourceImage PANEL = new SourceImage(HeadCropperTest.image(PANEL_HEAD), "image/png");

	private static final SourceImage BACKGROUND = new SourceImage(new byte[]{1}, "image/png");

	private static final SourceImage REFERENCE = new SourceImage(HeadCropperTest.image(REFERENCE_HEAD), "image/png");

	private static final List<SourceImage> REFERENCES = List.of(BACKGROUND, REFERENCE);

	private static final Figure FIGURE = new Figure("A", "bows", 2, true, null, null);

	private static final CaptionedImage REFERENCE_CLOSE_UP = new CaptionedImage("Image 1: the reference head.",
			HeadCropper.crop(REFERENCE.bytes(), REFERENCE_HEAD).orElseThrow(), "image/png");

	private static final CaptionedImage PANEL_CLOSE_UP = new CaptionedImage("Image 2: the panel's head.",
			HeadCropper.crop(PANEL.bytes(), PANEL_HEAD).orElseThrow(), "image/png");

	@Mock
	private FaceReviewClient faceReviewClient;

	@InjectMocks
	private FaceChecker faceChecker;

	@ParameterizedTest
	@MethodSource("verdicts")
	void check_headsFound_mapsVerdictToFailure(Verdict verdict, List<String> differences, List<Check> failures,
											   String note) {
		// given
		when(faceReviewClient.review(any(CaptionedImage.class), any(CaptionedImage.class)))
				.thenReturn(new ExtractionResponse<>(new FaceReview(differences, verdict), USAGE));

		// when
		var actual = check(FIGURE, List.of(PANEL_HEAD, REFERENCE_HEAD));

		// then
		assertEquals(new FaceChecker.Faces(failures, List.of(note), List.of(USAGE)), actual);
	}

	static Stream<Arguments> verdicts() {
		return Stream.of(
				Arguments.of(Verdict.SAME, List.of(), List.of(), "person-A-face close-up: SAME"),
				Arguments.of(Verdict.SAME, List.of("softer jaw"), List.of(),
						"person-A-face close-up: SAME - softer jaw"),
				Arguments.of(Verdict.DRIFTED, List.of("older", "longer nose"),
						List.of(new Check(ITEM, "close-ups of both heads", false, Severity.MAJOR, "older, longer nose")),
						"person-A-face close-up: DRIFTED - older, longer nose"),
				Arguments.of(Verdict.DIFFERENT, List.of(), List.of(new Check(ITEM, "close-ups of both heads", false,
						Severity.CRITICAL, "another face than the reference")), "person-A-face close-up: DIFFERENT"),
				Arguments.of(Verdict.UNCLEAR, List.of("no face"), List.of(),
						"person-A-face close-up: SKIPPED - no face in a close-up"));
	}

	@Test
	void check_headsFound_comparesCloseUpsOfReferenceAndPanel() {
		// given
		when(faceReviewClient.review(any(CaptionedImage.class), any(CaptionedImage.class)))
				.thenReturn(new ExtractionResponse<>(new FaceReview(List.of(), Verdict.SAME), USAGE));
		var sent = ArgumentCaptor.forClass(CaptionedImage.class);

		// when
		check(FIGURE, List.of(REFERENCE_HEAD, PANEL_HEAD));

		// then
		verify(faceReviewClient).review(sent.capture(), sent.capture());
		assertEquals(List.of(describe(REFERENCE_CLOSE_UP), describe(PANEL_CLOSE_UP)),
				sent.getAllValues().stream().map(FaceCheckerTest::describe).toList());
	}

	@ParameterizedTest
	@MethodSource("skipped")
	void check_facesNotComparable_skipsThemWithReason(Figure figure, List<Head> heads, String reason) {
		// when
		var actual = check(figure, heads);

		// then
		assertEquals(new FaceChecker.Faces(List.of(), List.of("person-A-face close-up: SKIPPED - " + reason),
				List.of()), actual);
		verify(faceReviewClient, never()).review(any(), any());
	}

	static Stream<Arguments> skipped() {
		var heads = List.of(PANEL_HEAD, REFERENCE_HEAD);
		return Stream.of(
				Arguments.of(new Figure("A", "bows", null, false, "a tall man", null), heads, "no reference image"),
				Arguments.of(new Figure("A", "bows", 2, false, null, new SceneLook(null, "a child", null)), heads,
						"other features than the portrait"),
				Arguments.of(FIGURE, null, "no usable head in the panel"),
				Arguments.of(FIGURE, List.of(REFERENCE_HEAD), "no usable head in the panel"),
				Arguments.of(FIGURE, List.of(new Head("B", 1, 700, 200, 800, 350), REFERENCE_HEAD),
						"no usable head in the panel"),
				Arguments.of(FIGURE, List.of(PANEL_HEAD), "no usable head in the reference"),
				Arguments.of(FIGURE, List.of(new Head("A", 1, 700, 200, 720, 230), REFERENCE_HEAD),
						"no usable head in the panel"));
	}

	@Test
	void check_portraitWithOtherClothes_comparesFace() {
		// given
		when(faceReviewClient.review(any(CaptionedImage.class), any(CaptionedImage.class)))
				.thenReturn(new ExtractionResponse<>(new FaceReview(List.of(), Verdict.SAME), USAGE));

		// when
		var actual = check(new Figure("A", "bows", 2, false, null, new SceneLook("a coat", " ", null)),
				List.of(PANEL_HEAD, REFERENCE_HEAD));

		// then
		assertEquals(List.of("person-A-face close-up: SAME"), actual.notes());
	}

	@Test
	void check_faceReviewFails_skipsFace() {
		// given
		when(faceReviewClient.review(any(CaptionedImage.class), any(CaptionedImage.class)))
				.thenThrow(new ExtractionException("refused"));

		// when
		var actual = check(FIGURE, List.of(PANEL_HEAD, REFERENCE_HEAD));

		// then
		assertEquals(new FaceChecker.Faces(List.of(),
				List.of("person-A-face close-up: SKIPPED - the face review failed"), List.of()), actual);
	}

	private FaceChecker.Faces check(Figure figure, List<Head> heads) {
		return faceChecker.check(PANEL, REFERENCES, List.of(figure), new PanelReview(List.of(), heads, ""), TARGET);
	}

	private static List<Object> describe(CaptionedImage image) {
		return List.of(image.caption(), image.mimeType(), Arrays.hashCode(image.bytes()));
	}
}
