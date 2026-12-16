package com.zeno.dto.common;

import java.time.Instant;

/**
 * Consistent envelope for every successful API response.
 *
 * @param success   always {@code true} for this type
 * @param message   short human-readable summary
 * @param data      response payload (omitted from JSON when {@code null})
 * @param timestamp server time when the response was produced
 */
public record ApiResponse<T>(boolean success, String message, T data, Instant timestamp) {

    public static <T> ApiResponse<T> ok(String message, T data) {
        return new ApiResponse<>(true, message, data, Instant.now());
    }

    public static ApiResponse<Void> ok(String message) {
        return new ApiResponse<>(true, message, null, Instant.now());
    }
}
