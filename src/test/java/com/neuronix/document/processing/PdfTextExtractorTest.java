package com.neuronix.document.processing;

import com.neuronix.config.DocumentProperties;
import com.neuronix.document.entity.FailureReason;
import com.neuronix.support.Pdfs;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PdfTextExtractorTest {

    private final PdfTextExtractor extractor = new PdfTextExtractor(new DocumentProperties(100, 3));

    private void assertFails(byte[] pdf, FailureReason reason) {
        assertThatThrownBy(() -> extractor.extract(pdf)).isInstanceOfSatisfying(ProcessingFailedException.class,
                exception -> assertThat(exception.getReason()).isEqualTo(reason));
    }

    @Test
    void keepsPageNumbers() throws Exception {
        List<PageText> pages = extractor.extract(Pdfs.withPages("Alpha", "", "Gamma"));

        assertThat(pages).extracting(PageText::page).containsExactly(1, 2, 3);
        assertThat(pages.get(2).text()).contains("Gamma");
    }

    @Test
    void explainsWhyAPdfCannotBeRead() throws Exception {
        assertFails("%PDF-1.7 nonsense".getBytes(), FailureReason.UNREADABLE);
        assertFails(new byte[0], FailureReason.UNREADABLE);
        assertFails(Pdfs.withPassword("secret", "text"), FailureReason.PASSWORD_PROTECTED);
        assertFails(Pdfs.withPages("1", "2", "3", "4"), FailureReason.TOO_MANY_PAGES);
    }
}
