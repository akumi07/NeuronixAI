package com.neuronix.job;

import com.neuronix.config.CorrelationIdFilter;
import lombok.RequiredArgsConstructor;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** The queue is a table in the same database, so saving a job is part of the caller's transaction. */
@Component
@RequiredArgsConstructor
class PostgresJobPublisher implements JobPublisher {

    private final JobStore store;
    private final JobWorker worker;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void publish(JobType type, long subjectId) {
        store.add(type, subjectId, MDC.get(CorrelationIdFilter.LOG_KEY));
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                worker.wake();
            }
        });
    }
}
