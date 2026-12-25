package com.neuronix.document.processing;

import com.neuronix.config.DocumentProperties;
import com.neuronix.document.entity.FailureReason;
import lombok.RequiredArgsConstructor;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.IOUtils;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

@Component
@RequiredArgsConstructor
class PdfTextExtractor {

    /** A small PDF can unpack to a huge amount of text. This also limits what one document can cost. */
    static final int MAX_CHARACTERS = 2_000_000;

    private final DocumentProperties properties;

    /** Returns the text of every page, including empty ones. */
    List<PageText> extract(byte[] pdf) {
        try (PDDocument document = Loader.loadPDF(pdf, "", null, null, IOUtils.createTempFileOnlyStreamCache())) {
            if (document.getNumberOfPages() > properties.maxPages()) {
                throw new ProcessingFailedException(FailureReason.TOO_MANY_PAGES);
            }
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            List<PageText> pages = new ArrayList<>();
            int characters = 0;
            for (int page = 1; page <= document.getNumberOfPages(); page++) {
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                String text = stripper.getText(document);
                characters += text.length();
                if (characters > MAX_CHARACTERS) {
                    throw new ProcessingFailedException(FailureReason.TOO_MUCH_TEXT);
                }
                pages.add(new PageText(page, text));
            }
            return pages;
        } catch (InvalidPasswordException exception) {
            throw new ProcessingFailedException(FailureReason.PASSWORD_PROTECTED);
        } catch (ProcessingFailedException exception) {
            throw exception;
        } catch (IOException | RuntimeException | StackOverflowError exception) {
            // Broken PDFs make the parser fail in many ways.
            throw new ProcessingFailedException(FailureReason.UNREADABLE);
        }
    }
}
