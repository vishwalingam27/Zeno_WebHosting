package com.zeno.dto.auth;

import java.time.Instant;

/**
 * Returned after a successful registration or login.
 *
 * @param accessToken signed JWT to be sent as {@code Authorization: Bearer <token>}
 * @param tokenType   always {@code Bearer}
 * @param expiresAt   instant after which the token is no longer accepted
 * @param user        safe public view of the authenticated account (never the password hash)
 */
public record AuthResponse(String accessToken, String tokenType, Instant expiresAt, UserResponse user) {

    public static final String BEARER = "Bearer";

    public AuthResponse(String accessToken, Instant expiresAt, UserResponse user) {
        this(accessToken, BEARER, expiresAt, user);
    }
}
