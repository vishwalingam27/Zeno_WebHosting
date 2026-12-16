package com.zeno.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings for serving uploaded static websites under {@code /sites/**}.
 *
 * @param csp Content-Security-Policy header sent with every hosted file
 *            (override with {@code ZENO_HOSTED_CSP})
 */
@ConfigurationProperties(prefix = "app.hosting")
public record HostingProperties(String csp) {

    public static final String DEFAULT_CSP =
            "default-src 'self'; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; "
                    + "img-src 'self' data: blob:; font-src 'self' data:; media-src 'self'; connect-src 'self'; "
                    + "object-src 'none'; base-uri 'self'; form-action 'self'; frame-ancestors 'none'";

    public HostingProperties {
        if (csp == null || csp.isBlank()) {
            csp = DEFAULT_CSP;
        }
    }
}
