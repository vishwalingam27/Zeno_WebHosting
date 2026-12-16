package com.zeno.security;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class InMemoryTokenRevocationStoreTest {

    private final InMemoryTokenRevocationStore store = new InMemoryTokenRevocationStore();

    @Test
    void reportsRevokedTokenUntilExpiry() {
        Instant expiresAt = Instant.now().plusSeconds(300);

        assertThat(store.isRevoked("jti-1")).isFalse();
        store.revoke("jti-1", expiresAt);

        assertThat(store.isRevoked("jti-1")).isTrue();
        assertThat(store.isRevoked("jti-2")).isFalse();
    }

    @Test
    void forgetsTokensWhoseNaturalExpiryHasPassed() {
        store.revoke("jti-expired", Instant.now().minusSeconds(1));

        // The token itself is already invalid; the store does not need to remember it.
        assertThat(store.isRevoked("jti-expired")).isFalse();
    }

    @Test
    void revokingAgainExtendsTheRememberedExpiry() {
        Instant now = Instant.now();
        store.revoke("jti-1", now.minusSeconds(5));
        store.revoke("jti-1", now.plusSeconds(60));

        assertThat(store.isRevoked("jti-1")).isTrue();
    }
}
