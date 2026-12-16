package com.zeno.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * General security settings bound from {@code app.security.*}.
 *
 * @param bcryptStrength BCrypt work factor (4-31). Production default is 12;
 *                       tests use a low value to stay fast.
 */
@ConfigurationProperties(prefix = "app.security")
public record SecurityProperties(int bcryptStrength) {

    private static final int DEFAULT_BCRYPT_STRENGTH = 12;
    private static final int MIN_BCRYPT_STRENGTH = 4;
    private static final int MAX_BCRYPT_STRENGTH = 31;

    public SecurityProperties {
        if (bcryptStrength < MIN_BCRYPT_STRENGTH || bcryptStrength > MAX_BCRYPT_STRENGTH) {
            bcryptStrength = DEFAULT_BCRYPT_STRENGTH;
        }
    }
}
