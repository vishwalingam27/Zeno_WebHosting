package com.zeno.util;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Resolves the client IP address used for rate limiting and audit logs.
 *
 * <p>Only the transport-level remote address is used. Forwarding headers such
 * as {@code X-Forwarded-For} are client-controlled and are therefore not trusted
 * (trusting them blindly would let anyone bypass rate limits). When running
 * behind a reverse proxy, configure the proxy/forward-header strategy so the
 * remote address reflects the real client.</p>
 */
public final class ClientIpResolver {

    private ClientIpResolver() {
    }

    public static String resolve(HttpServletRequest request) {
        String remoteAddress = request.getRemoteAddr();
        return (remoteAddress == null || remoteAddress.isBlank()) ? "unknown" : remoteAddress;
    }
}
