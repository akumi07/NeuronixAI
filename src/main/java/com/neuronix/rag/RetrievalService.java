package com.neuronix.rag;

import com.neuronix.document.entity.Document;
import com.neuronix.document.entity.DocumentStatus;
import com.neuronix.document.repository.DocumentRepository;
import com.neuronix.exception.DocumentNotFoundException;
import com.neuronix.rag.embedding.EmbeddingService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Finds the passages that match a question, only inside the given documents of the given user. */
@Service
@RequiredArgsConstructor
public class RetrievalService {

    private static final int EXACT_SEARCH_MAX_CHUNKS = 10_000;

    private final DocumentRepository documents;
    private final EmbeddingService embeddingService;
    private final ChunkSearchRepository chunks;

    /**
     * Best match first. Documents that are not READY are skipped. If any document is missing or belongs to someone
     * else, the whole request fails with 404.
     */
    public List<RetrievedChunk> retrieve(Long userId, Collection<Long> documentIds, String query, int topK) {
        Map<Long, Document> owned = documents.findByUserIdAndIdIn(userId, documentIds).stream()
                .collect(Collectors.toMap(Document::getId, Function.identity()));
        for (Long documentId : documentIds) {
            if (!owned.containsKey(documentId)) {
                throw new DocumentNotFoundException(documentId);
            }
        }
        long chunksInScope = owned.values().stream()
                .filter(document -> document.getStatus() == DocumentStatus.READY)
                .mapToLong(Document::getChunkCount)
                .sum();
        if (chunksInScope == 0) {
            return List.of();
        }
        float[] embedding = embeddingService.generateEmbedding(query);
        return chunksInScope <= EXACT_SEARCH_MAX_CHUNKS
                ? chunks.searchExact(userId, owned.keySet(), embedding, topK)
                : chunks.searchIndexed(userId, owned.keySet(), embedding, topK);
    }
}
