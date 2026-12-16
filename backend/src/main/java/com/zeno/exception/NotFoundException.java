package com.zeno.exception;

import org.springframework.http.HttpStatus;

/**
 * 404 - the requested resource does not exist, or it belongs to another user
 * and is deliberately reported as "not found" to avoid leaking its existence.
 */
public class NotFoundException extends ApiException {

    public NotFoundException(String message) {
        super(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, message);
    }
}
