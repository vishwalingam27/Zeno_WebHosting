package com.zeno.security;

import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thread-safe, in-memory {@link TokenRevocationStore} suitable for a single
 * backend instance. Expired entries are purged lazily so the map cannot grow
 * without bound.
 */
@Component
public class InMemoryTokenRevocationStore implements TokenRevocationStore {

    private final ConcurrentHashMap<String, Instant> revokedTokens = new ConcurrentHashMap<>();
    private final Clock clock;

    public InMemoryTokenRevocationStore() {
        this(Clock.systemUTC());
    }

    InMemoryTokenRevocationStore(Clock clock) {
        this.clock = clock;
    }

    @Override
    public void revoke(String jti, Instant expiresAt) {
        purgeExpired();
        revokedTokens.put(jti, expiresAt);
    }

    @Override
    public boolean isRevoked(String jti) {
        Instant expiresAt = revokedTokens.get(jti);
        if (expiresAt == null) {
            return false;
        }
        if (!expiresAt.isAfter(clock.instant())) {
            // The token has expired on its own; no need to remember it any longer.
            revokedTokens.remove(jti, expiresAt);
            return false;
        }
        return true;
    }

    private void purgeExpired() {
        Instant now = clock.instant();
        revokedTokens.entrySet().removeIf(entry -> !entry.getValue().isAfter(now));
    }
}
