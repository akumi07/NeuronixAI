package com.neuronix.document.processing;

import com.neuronix.config.AsyncConfig;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Processes documents on a background thread of this server. Work that is waiting is lost on a restart; the user can
 * then start it again. Phase 3 replaces this class with the job queue.
 */
@Component
@RequiredArgsConstructor
class InProcessDocumentWorker {

    private final DocumentProcessor processor;

    @Async(AsyncConfig.DOCUMENT_EXECUTOR)
    @TransactionalEventListener
    public void onQueued(DocumentQueued event) {
        processor.process(event.documentId());
    }
}
