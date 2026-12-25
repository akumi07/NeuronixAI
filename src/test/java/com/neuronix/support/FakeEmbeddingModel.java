package com.neuronix.support;

import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;

import java.util.List;
import java.util.stream.IntStream;

/** Texts that share words get similar vectors. Enough to test search without calling OpenAI. */
public class FakeEmbeddingModel implements EmbeddingModel {

    public volatile boolean failing;

    @Override
    public EmbeddingResponse call(EmbeddingRequest request) {
        if (failing) {
            throw new IllegalStateException("AI is down");
        }
        List<String> texts = request.getInstructions();
        return new EmbeddingResponse(IntStream.range(0, texts.size())
                .mapToObj(i -> new Embedding(vector(texts.get(i)), i)).toList());
    }

    @Override
    public float[] embed(Document document) {
        return vector(document.getText());
    }

    public static float[] vector(String text) {
        float[] vector = new float[1536];
        for (String word : text.toLowerCase().split("[^a-z0-9]+")) {
            if (word.length() > 3) {
                vector[Math.floorMod(word.hashCode() * 31, vector.length)] += 1;
            }
        }
        vector[0] += 0.01f; // cosine distance needs a vector that is not zero
        return vector;
    }
}
