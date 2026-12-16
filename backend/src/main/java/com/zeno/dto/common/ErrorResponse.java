package com.zeno.dto.common;

import java.time.Instant;
import java.util.Map;

/**
 * Consistent envelope for every API error response. It never carries stack
 * traces, SQL messages or filesystem paths.
 *
 * @param success     always {@code false}
 * @param code        stable machine-readable error code (see {@code ErrorCodes})
 * @param message     safe, human-readable explanation
 * @param fieldErrors optional per-field validation messages (keyed by field name)
 * @param path        request path that produced the error
 * @param timestamp   server time when the error was produced
 */
public record ErrorResponse(boolean success, String code, String message,
                            Map<String, String> fieldErrors, String path, Instant timestamp) {

    public static ErrorResponse of(String code, String message, Map<String, String> fieldErrors, String path) {
        Map<String, String> fields = (fieldErrors == null || fieldErrors.isEmpty()) ? null : Map.copyOf(fieldErrors);
        return new ErrorResponse(false, code, message, fields, path, Instant.now());
    }
}
