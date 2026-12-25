package com.neuronix.document.entity;

public enum DocumentStatus {
    /** Stored before processing existed. The user can start processing. */
    UPLOADED,
    QUEUED,
    PROCESSING,
    /** Can be searched. */
    READY,
    FAILED
}
