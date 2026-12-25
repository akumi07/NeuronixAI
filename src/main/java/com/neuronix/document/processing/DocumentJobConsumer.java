package com.neuronix.document.processing;

import com.neuronix.document.entity.FailureReason;
import com.neuronix.exception.AiUnavailableException;
import com.neuronix.job.JobConsumer;
import com.neuronix.job.JobType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class DocumentJobConsumer implements JobConsumer {

    private final DocumentProcessor processor;
    private final ProcessingStore store;

    @Override
    public JobType type() {
        return JobType.PROCESS_DOCUMENT;
    }

    @Override
    public void run(long documentId) {
        processor.process(documentId);
    }

    @Override
    public void giveUp(long documentId, Exception lastError) {
        store.fail(documentId, lastError instanceof AiUnavailableException
                ? FailureReason.AI_UNAVAILABLE : FailureReason.INTERNAL);
    }
}
