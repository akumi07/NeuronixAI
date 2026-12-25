package com.neuronix.exception;

import org.springframework.http.HttpStatus;

public class KnowledgeBaseNotFoundException extends ApiException {

    public KnowledgeBaseNotFoundException(Long knowledgeBaseId) {
        super(HttpStatus.NOT_FOUND, "KNOWLEDGE_BASE_NOT_FOUND", "Knowledge base not found: " + knowledgeBaseId);
    }
}
