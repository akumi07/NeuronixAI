package com.neuronix.job;

/** Does the work for one type of job. */
public interface JobConsumer {

    JobType type();

    /**
     * May run more than once for the same subject, also after it succeeded, so running it again must do no harm.
     * An exception means "try again later". Handle failures that would only repeat, and return normally.
     */
    void run(long subjectId);

    /** All attempts have failed. */
    void giveUp(long subjectId, Exception lastError);
}
