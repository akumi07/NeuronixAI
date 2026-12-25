package com.neuronix.document.processing;

/** Published inside the transaction that queues a document. */
public record DocumentQueued(Long documentId) {
}
