package com.neuronix.rag.retrieval.service;

import com.neuronix.exception.BadRequestException;
import com.neuronix.rag.embedding.EmbeddingService;
import com.neuronix.rag.retrieval.dto.RetrievalResult;
import com.neuronix.rag.retrieval.repository.DocumentRetrievalRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class DocumentRetrievalService {

    private static final int MAX_TOP_K = 20;

    private final EmbeddingService embeddingService;
    private final DocumentRetrievalRepository documentRetrievalRepository;

    public List<RetrievalResult> retrieveRelevantChunks(
            Long documentId,
            String question,
            int topK
    ) {

        if (question == null || question.isBlank()) {
            throw new BadRequestException(
                    "Question must not be empty"
            );
        }

        if (topK < 1 || topK > MAX_TOP_K) {
            throw new BadRequestException(
                    "topK must be between 1 and 20"
            );
        }

        float[] queryEmbedding =
                embeddingService.generateEmbedding(question);

        return documentRetrievalRepository.findSimilarChunks(
                documentId,
                queryEmbedding,
                topK
        );
    }
}