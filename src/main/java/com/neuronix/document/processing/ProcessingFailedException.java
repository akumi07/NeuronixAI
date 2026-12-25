package com.neuronix.document.processing;

import com.neuronix.document.entity.FailureReason;
import lombok.Getter;

@Getter
class ProcessingFailedException extends RuntimeException {

    private final FailureReason reason;

    ProcessingFailedException(FailureReason reason) {
        super(reason.name());
        this.reason = reason;
    }
}
