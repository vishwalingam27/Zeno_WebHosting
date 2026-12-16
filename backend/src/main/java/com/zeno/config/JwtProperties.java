package com.zeno.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.charset.StandardCharsets;

/**
 * JWT settings bound from {@code app.jwt.*}.
 *
 * <p>The signing secret has no default and is never hardcoded: it must come from
 * the {@code ZENO_JWT_SECRET} environment variable. Construction fails fast at
 * startup if the secret is missing or shorter than 256 bits.</p>
 */
@ConfigurationProperties(prefix = "app.jwt")
public record JwtProperties(String secret, String issuer, long accessTokenExpirationMinutes) {

    /**
     * HS256 requires a key of at least 256 bits (32 bytes).
     */
    public static final int MIN_SECRET_BYTES = 32;

    private static final String DEFAULT_ISSUER = "zeno";
    private static final long DEFAULT_EXPIRATION_MINUTES = 30;

    public JwtProperties {
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException(
                    "JWT signing secret is missing. Set the ZENO_JWT_SECRET environment variable to a "
                            + "random value of at least " + MIN_SECRET_BYTES + " bytes.");
        }
        if (secret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_BYTES) {
            throw new IllegalStateException(
                    "JWT signing secret is too short. ZENO_JWT_SECRET must be at least "
                            + MIN_SECRET_BYTES + " bytes (256 bits) long.");
        }
        if (issuer == null || issuer.isBlank()) {
            issuer = DEFAULT_ISSUER;
        }
        if (accessTokenExpirationMinutes <= 0) {
            accessTokenExpirationMinutes = DEFAULT_EXPIRATION_MINUTES;
        }
    }
}
