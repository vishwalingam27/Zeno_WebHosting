package com.zeno.exception;

import org.springframework.http.HttpStatus;

/**
 * 401 - authentication is missing or the supplied credentials are not valid.
 */
public class UnauthorizedException extends ApiException {

    public UnauthorizedException(String code, String message) {
        super(HttpStatus.UNAUTHORIZED, code, message);
    }
}
