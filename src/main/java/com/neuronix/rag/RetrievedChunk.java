package com.neuronix.rag;

/**
 * A passage that matches a question.
 *
 * @param page  starts at 1
 * @param score cosine similarity, higher is better
 */
public record RetrievedChunk(Long chunkId, Long documentId, int page, String text, double score) {
}
