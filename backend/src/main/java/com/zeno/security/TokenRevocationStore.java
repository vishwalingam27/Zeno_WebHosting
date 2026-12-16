package com.zeno.security;

import java.time.Instant;

/**
 * Tracks logged-out tokens until their natural expiry. Kept behind an interface
 * so a shared store (for example Redis) can replace the in-memory default when
 * the backend is scaled to several instances.
 */
public interface TokenRevocationStore {

    /**
     * Revokes the token with the given {@code jti} until {@code expiresAt}.
     * After expiry the entry can be forgotten because the token is invalid anyway.
     */
    void revoke(String jti, Instant expiresAt);

    boolean isRevoked(String jti);
}
