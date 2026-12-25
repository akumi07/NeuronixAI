package com.neuronix.rag.embedding;

import com.neuronix.exception.AiUnavailableException;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/** Throws AiUnavailableException when the model cannot be reached. */
@Service
@RequiredArgsConstructor
public class EmbeddingService {

    /** Chunks have at most 1000 characters, so a batch stays far below OpenAI's limit per request. */
    private static final int BATCH_SIZE = 100;

    private final EmbeddingModel embeddingModel;

    public float[] generateEmbedding(String text) {
        return generateEmbeddings(List.of(text)).getFirst();
    }

    public List<float[]> generateEmbeddings(List<String> texts) {
        List<float[]> embeddings = new ArrayList<>(texts.size());
        try {
            for (int start = 0; start < texts.size(); start += BATCH_SIZE) {
                embeddings.addAll(embeddingModel.embed(
                        texts.subList(start, Math.min(start + BATCH_SIZE, texts.size()))));
            }
        } catch (RuntimeException exception) {
            throw new AiUnavailableException(exception);
        }
        return embeddings;
    }
}
