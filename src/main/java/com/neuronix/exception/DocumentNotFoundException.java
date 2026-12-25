package com.neuronix.exception;

import org.springframework.http.HttpStatus;

public class DocumentNotFoundException extends ApiException {

    public DocumentNotFoundException(Long documentId) {
        super(HttpStatus.NOT_FOUND, "DOCUMENT_NOT_FOUND", "Document not found: " + documentId);
    }
}
