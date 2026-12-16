package com.zeno.storage;

/**
 * Raised when an uploaded archive violates a validation or extraction rule.
 * The message is always a safe, user-facing explanation: it never contains
 * stack traces, internal paths or raw ZIP metadata that could leak server
 * details. The deployment pipeline stores {@link #getMessage()} as the
 * deployment's {@code errorMessage}.
 */
public class ArchiveValidationException extends RuntimeException {

    public ArchiveValidationException(String message) {
        super(message);
    }
}
