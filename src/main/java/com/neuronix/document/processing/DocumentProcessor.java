package com.neuronix.document.processing;

import com.neuronix.document.entity.Document;
import com.neuronix.document.entity.FailureReason;
import com.neuronix.document.storage.DocumentStorage;
import com.neuronix.exception.AiUnavailableException;
import com.neuronix.rag.embedding.EmbeddingService;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Turns a stored PDF into searchable chunks. Safe to run twice: only one run can claim a document, and the result
 * replaces all earlier chunks at once. No transaction is open during downloads and AI calls.
 */
@Component
@RequiredArgsConstructor
public class DocumentProcessor {

    private static final Logger log = LoggerFactory.getLogger(DocumentProcessor.class);

    private final ProcessingStore store;
    private final DocumentStorage storage;
    private final PdfTextExtractor extractor;
    private final TextChunker chunker;
    private final EmbeddingService embeddingService;

    public void process(Long documentId) {
        Document document = store.claim(documentId).orElse(null);
        if (document == null) {
            return; // deleted meanwhile, or another run has it
        }
        try {
            List<PageText> pages = extractor.extract(storage.load(document.getStoragePath()));
            List<PageText> chunks = chunker.chunk(pages);
            if (chunks.isEmpty()) {
                throw new ProcessingFailedException(FailureReason.NO_TEXT);
            }
            List<float[]> embeddings =
                    embeddingService.generateEmbeddings(chunks.stream().map(PageText::text).toList());
            store.complete(documentId, pages.size(), chunks, embeddings);
            log.info("Document {} is ready: {} pages, {} chunks", documentId, pages.size(), chunks.size());
        } catch (ProcessingFailedException exception) {
            log.info("Document {} failed: {}", documentId, exception.getReason());
            store.fail(documentId, exception.getReason());
        } catch (AiUnavailableException exception) {
            log.warn("Document {} failed: the AI service is not available", documentId, exception);
            store.fail(documentId, FailureReason.AI_UNAVAILABLE);
        } catch (RuntimeException exception) {
            log.error("Document {} failed", documentId, exception);
            store.fail(documentId, FailureReason.INTERNAL);
        }
    }
}
