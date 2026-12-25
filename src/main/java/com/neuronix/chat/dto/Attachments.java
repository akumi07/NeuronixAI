package com.neuronix.chat.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.Set;

/** What the agents may read in a chat. Both lists are optional. */
public record Attachments(
        @Size(max = 50) Set<@NotNull Long> knowledgeBaseIds,
        @Size(max = 100) Set<@NotNull Long> documentIds
) {
    public Attachments {
        knowledgeBaseIds = knowledgeBaseIds == null ? Set.of() : knowledgeBaseIds;
        documentIds = documentIds == null ? Set.of() : documentIds;
    }

    public boolean isEmpty() {
        return knowledgeBaseIds.isEmpty() && documentIds.isEmpty();
    }
}
