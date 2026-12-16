package com.zeno.exception;

import org.springframework.http.HttpStatus;

import java.util.Map;

/**
 * 409 - the request conflicts with the current state (for example a taken username).
 */
public class ConflictException extends ApiException {

    public ConflictException(String code, String message) {
        super(HttpStatus.CONFLICT, code, message);
    }

    public ConflictException(String code, String message, Map<String, String> fieldErrors) {
        super(HttpStatus.CONFLICT, code, message, fieldErrors);
    }
}
