package com.neuronix.rag.embedding;

import com.neuronix.exception.BadRequestException;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class EmbeddingService {

    private final EmbeddingModel embeddingModel;

    public float[] generateEmbedding(String text) {

        if (text == null || text.isBlank()) {
            throw new BadRequestException(
                    "Text must not be empty"
            );
        }

        return embeddingModel.embed(text);
    }
}