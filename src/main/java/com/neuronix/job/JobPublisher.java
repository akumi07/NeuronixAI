package com.neuronix.job;

/** Adds background work. To move to another queue (SQS, Kafka), replace the classes behind this and JobConsumer. */
public interface JobPublisher {

    /**
     * Must be called inside the transaction that makes the work necessary. Both are saved together, so a crash can
     * neither lose the job nor leave a job for something that was never saved.
     *
     * @param subjectId what the job is about, such as a document id
     */
    void publish(JobType type, long subjectId);
}
