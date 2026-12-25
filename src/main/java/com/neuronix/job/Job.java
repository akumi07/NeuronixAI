package com.neuronix.job;

import java.util.UUID;

/** A job that this server has reserved. Only the holder of the lease token may change it. */
record Job(long id, JobType type, long subjectId, int attempts, UUID leaseToken, String correlationId) {
}
