package com.neuronix.knowledgebase.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;

/** @param readyDocumentCount documents that can be searched */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record KnowledgeBaseResponse(
        Long id,
        String name,
        String description,
        Long documentCount,
        Long readyDocumentCount,
        Instant createdAt,
        Instant updatedAt
) {
}
