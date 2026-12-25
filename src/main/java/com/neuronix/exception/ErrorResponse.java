package com.neuronix.exception;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.Map;

/**
 * The only error body this API returns. Same shape as the ai-service (docs/contracts/ai-service.yaml).
 *
 * @param error stable, machine-readable code such as VALIDATION_FAILED
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ErrorResponse(
        Instant timestamp,
        int status,
        String error,
        String message,
        String path,
        Map<String, String> fieldErrors
) {
    public static ErrorResponse of(HttpStatus status, String code, String message, String path) {
        return new ErrorResponse(Instant.now(), status.value(), code, message, path, null);
    }

    public static ErrorResponse validation(String path, Map<String, String> fieldErrors) {
        return new ErrorResponse(Instant.now(), HttpStatus.BAD_REQUEST.value(), "VALIDATION_FAILED",
                "Request has invalid fields", path, fieldErrors);
    }

    /** For errors raised by the framework: a generic message, so no internals leak. */
    public static ErrorResponse generic(HttpStatus status, String path) {
        return switch (status) {
            case UNAUTHORIZED -> of(status, "UNAUTHORIZED", "Please sign in", path);
            case FORBIDDEN -> of(status, "FORBIDDEN", "You are not allowed to do that", path);
            case NOT_FOUND -> of(status, "ENDPOINT_NOT_FOUND", "No such endpoint", path);
            case METHOD_NOT_ALLOWED -> of(status, "METHOD_NOT_ALLOWED", "Method not supported here", path);
            case CONTENT_TOO_LARGE -> of(status, "FILE_TOO_LARGE", "The file is too large", path);
            default -> status.is4xxClientError()
                    ? of(status, status.name(), "The request is not valid", path)
                    : of(status, status.name(), "Something went wrong", path);
        };
    }
}
