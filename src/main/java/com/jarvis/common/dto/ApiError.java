package com.jarvis.common.dto;

import java.time.Instant;
import java.util.List;

/**
 * Standard error response payload returned across all REST endpoints.
 */
public record ApiError(
        Instant timestamp,
        int status,
        String error,
        String message,
        String path,
        List<FieldErrorDetail> fieldErrors
) {
    public record FieldErrorDetail(String field, String message) {}
}
