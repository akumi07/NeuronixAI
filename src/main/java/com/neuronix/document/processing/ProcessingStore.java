package com.neuronix.document.processing;

import com.neuronix.document.entity.Document;
import com.neuronix.document.entity.DocumentStatus;
import com.neuronix.document.entity.FailureReason;
import com.neuronix.document.repository.DocumentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;

/** The short database steps of processing. Each one locks the document and checks that this run may still write. */
@Component
@RequiredArgsConstructor
@Transactional
class ProcessingStore {

    private static final int BATCH_SIZE = 100;

    private final DocumentRepository documents;
    private final JdbcTemplate jdbcTemplate;

    Optional<Document> claim(Long documentId) {
        Optional<Document> document = lock(documentId, DocumentStatus.QUEUED);
        document.ifPresent(found -> found.changeStatus(DocumentStatus.PROCESSING));
        return document;
    }

    void complete(Long documentId, int pageCount, List<PageText> chunks, List<float[]> embeddings) {
        lock(documentId, DocumentStatus.PROCESSING).ifPresent(document -> {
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
        });
    }

    void fail(Long documentId, FailureReason reason) {
        lock(documentId, DocumentStatus.PROCESSING).ifPresent(document -> {
            document.changeStatus(DocumentStatus.FAILED);
            document.setFailureReason(reason);
        });
    }

    private Optional<Document> lock(Long documentId, DocumentStatus expected) {
        return documents.findLockedById(documentId).filter(document -> document.getStatus() == expected);
    }
}
