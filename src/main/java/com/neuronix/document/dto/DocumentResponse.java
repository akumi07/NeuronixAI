package com.neuronix.document.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.neuronix.document.entity.Document;
import com.neuronix.document.entity.DocumentStatus;

import java.time.LocalDateTime;

/** @param failureReason a sentence for the user, only when the status is FAILED */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record DocumentResponse(
        Long id,
        String fileName,
        String fileType,
        Long fileSize,
        DocumentStatus status,
        String failureReason,
        Integer pageCount,
        int chunkCount,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static DocumentResponse of(Document document) {
        return new DocumentResponse(
                document.getId(),
                document.getFileName(),
                document.getFileType(),
                document.getFileSize(),
                document.getStatus(),
                document.getFailureReason() == null ? null : document.getFailureReason().getMessage(),
                document.getPageCount(),
                document.getChunkCount(),
                document.getCreatedAt(),
                document.getUpdatedAt());
    }
}
