package com.highlight.service.support;

import com.highlight.event.BookUploadedEvent;
import com.highlight.service.BookExtractionService;
import com.highlight.service.PortraitService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.inOrder;

@ExtendWith(MockitoExtension.class)
class ExtractionJobLauncherTest {

	@Mock
	private BookExtractionService extractionService;

	@Mock
	private PortraitService portraitService;

	@InjectMocks
	private ExtractionJobLauncher launcher;

	@Test
	void onBookUploaded_runsExtractionThenEagerPortraits() {
		// when
		launcher.onBookUploaded(new BookUploadedEvent(3L));

		// then
		var order = inOrder(extractionService, portraitService);
		order.verify(extractionService).extract(3L);
		order.verify(portraitService).generateInitial(3L);
	}
}
