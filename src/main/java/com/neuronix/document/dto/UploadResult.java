package com.neuronix.document.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.neuronix.exception.ApiException;

/** One file of a batch: either the document, or an error code with a message. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record UploadResult(String fileName, DocumentResponse document, String error, String message) {

    public static UploadResult stored(String fileName, DocumentResponse document) {
        return new UploadResult(fileName, document, null, null);
    }

    public static UploadResult rejected(String fileName, ApiException exception) {
        return new UploadResult(fileName, null, exception.getCode(), exception.getMessage());
    }
}
