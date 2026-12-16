package com.zeno.exception;

import org.springframework.http.HttpStatus;

import java.util.Map;

/**
 * 400 - the request is syntactically valid but violates a business rule.
 */
public class BadRequestException extends ApiException {

    public BadRequestException(String code, String message) {
        super(HttpStatus.BAD_REQUEST, code, message);
    }

    public BadRequestException(String code, String message, Map<String, String> fieldErrors) {
        super(HttpStatus.BAD_REQUEST, code, message, fieldErrors);
    }
}
