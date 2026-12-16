package com.zeno.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Rate limits bound from {@code app.rate-limit.*}. Limits are requests allowed
 * per client IP within a sliding one-minute window.
 */
@ConfigurationProperties(prefix = "app.rate-limit")
public record RateLimitProperties(boolean enabled, int authRequestsPerMinute, int uploadRequestsPerMinute) {

    private static final int DEFAULT_AUTH_LIMIT = 10;
    private static final int DEFAULT_UPLOAD_LIMIT = 5;

    public RateLimitProperties {
        if (authRequestsPerMinute <= 0) {
            authRequestsPerMinute = DEFAULT_AUTH_LIMIT;
        }
        if (uploadRequestsPerMinute <= 0) {
            uploadRequestsPerMinute = DEFAULT_UPLOAD_LIMIT;
        }
    }
}
