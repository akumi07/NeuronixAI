package com.neuronix.document.processing;

import com.neuronix.document.entity.Document;
import com.neuronix.document.entity.DocumentStatus;
import com.neuronix.document.entity.FailureReason;
import com.neuronix.document.repository.DocumentRepository;
import com.neuronix.notification.NotificationEvent;
import com.neuronix.notification.NotificationType;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;

/** The short database steps of processing. Each one locks the document and changes it only while it is not finished. */
@Component
@RequiredArgsConstructor
@Transactional
class ProcessingStore {

    private static final int BATCH_SIZE = 100;

    private final DocumentRepository documents;
    private final JdbcTemplate jdbcTemplate;
    private final ApplicationEventPublisher events;

    /** PROCESSING is accepted too: an earlier attempt failed or its server stopped. */
    Optional<Document> start(Long documentId) {
        Optional<Document> document = documents.findLockedById(documentId).filter(ProcessingStore::isOpen);
        document.ifPresent(found -> found.changeStatus(DocumentStatus.PROCESSING));
        return document;
    }

    void complete(Long documentId, int pageCount, List<PageText> chunks, List<float[]> embeddings) {
        documents.findLockedById(documentId).filter(ProcessingStore::isOpen).ifPresent(document -> {
            jdbcTemplate.update("DELETE FROM document_chunks WHERE document_id = ?", documentId);
            jdbcTemplate.batchUpdate("""
                            INSERT INTO document_chunks (document_id, chunk_index, page_number, content, embedding)
                            VALUES (?, ?, ?, ?, CAST(? AS vector))
                            """,
                    IntStream.range(0, chunks.size()).boxed().toList(), BATCH_SIZE, (statement, index) -> {
                        statement.setLong(1, documentId);
                        statement.setInt(2, index);
                        statement.setInt(3, chunks.get(index).page());
                        statement.setString(4, chunks.get(index).text());
                        statement.setString(5, Arrays.toString(embeddings.get(index)));
                    });
            document.setPageCount(pageCount);
            document.setChunkCount(chunks.size());
            document.changeStatus(DocumentStatus.READY);
            notifyOwner(document, NotificationType.DOCUMENT_READY);
        });
    }

    void fail(Long documentId, FailureReason reason) {
        documents.findLockedById(documentId).filter(ProcessingStore::isOpen).ifPresent(document -> {
            document.changeStatus(DocumentStatus.FAILED);
            document.setFailureReason(reason);
            notifyOwner(document, NotificationType.DOCUMENT_FAILED);
        });
    }

    private void notifyOwner(Document document, NotificationType type) {
        events.publishEvent(new NotificationEvent(
                document.getUser().getId(), type, document.getId(), document.getFileName()));
    }

    private static boolean isOpen(Document document) {
        return document.getStatus() == DocumentStatus.QUEUED || document.getStatus() == DocumentStatus.PROCESSING;
    }
}
