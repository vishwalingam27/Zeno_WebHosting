package com.zeno.config;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtPropertiesTest {

    private static final String VALID_SECRET = "0123456789abcdef0123456789abcdef";

    @Test
    void acceptsSecretOfExactly32BytesAndAppliesDefaults() {
        JwtProperties properties = new JwtProperties(VALID_SECRET, "  ", 0);

        assertThat(properties.secret()).isEqualTo(VALID_SECRET);
        assertThat(properties.issuer()).isEqualTo("zeno");
        assertThat(properties.accessTokenExpirationMinutes()).isEqualTo(30);
    }

    @Test
    void rejectsMissingSecret() {
        assertThatThrownBy(() -> new JwtProperties(null, "zeno", 30))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ZENO_JWT_SECRET");
        assertThatThrownBy(() -> new JwtProperties("   ", "zeno", 30))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ZENO_JWT_SECRET");
    }

    @Test
    void rejectsSecretShorterThan256Bits() {
        assertThatThrownBy(() -> new JwtProperties("too-short-secret", "zeno", 30))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("at least 32 bytes");
    }
}
