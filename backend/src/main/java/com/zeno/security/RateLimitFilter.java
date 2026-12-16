package com.zeno.security;

import com.zeno.config.RateLimitProperties;
import com.zeno.exception.ErrorCodes;
import com.zeno.service.AuditService;
import com.zeno.util.ClientIpResolver;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Applies per-IP sliding-window limits to sensitive endpoints:
 * <ul>
 *   <li>{@code POST /api/auth/register}, {@code POST /api/auth/login} and
 *       {@code PUT /api/auth/change-password} share the "auth" bucket
 *       (default 10 requests/minute);</li>
 *   <li>{@code POST /api/websites/upload} uses the "upload" bucket
 *       (default 5 requests/minute).</li>
 * </ul>
 * Rejected requests receive HTTP 429 with a {@code Retry-After} header and the
 * standard error envelope.
 */
public class RateLimitFilter extends OncePerRequestFilter {

    private final RateLimitService rateLimitService;
    private final RateLimitProperties properties;
    private final SecurityErrorWriter errorWriter;
    private final AuditService auditService;

    public RateLimitFilter(RateLimitService rateLimitService, RateLimitProperties properties,
                           SecurityErrorWriter errorWriter, AuditService auditService) {
        this.rateLimitService = rateLimitService;
        this.properties = properties;
        this.errorWriter = errorWriter;
        this.auditService = auditService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        Rule rule = resolveRule(request);
        if (properties.enabled() && rule != null) {
            String bucketKey = rule.group() + ":" + ClientIpResolver.resolve(request);
            RateLimitService.Decision decision = rateLimitService.tryAcquire(bucketKey, rule.limitPerMinute());
            if (!decision.allowed()) {
                auditService.rateLimitExceeded(rule.group(), ClientIpResolver.resolve(request), request.getRequestURI());
                response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(decision.retryAfterSeconds()));
                errorWriter.write(request, response, HttpStatus.TOO_MANY_REQUESTS,
                        ErrorCodes.RATE_LIMIT_EXCEEDED,
                        "Too many requests. Please wait " + decision.retryAfterSeconds()
                                + " seconds and try again.");
                return;
            }
        }
        filterChain.doFilter(request, response);
    }

    private Rule resolveRule(HttpServletRequest request) {
        String path = request.getRequestURI();
        String contextPath = request.getContextPath();
        if (contextPath != null && !contextPath.isEmpty() && path.startsWith(contextPath)) {
            path = path.substring(contextPath.length());
        }
        String method = request.getMethod();

        boolean isAuthRequest = ("POST".equals(method)
                && (path.equals("/api/auth/login") || path.equals("/api/auth/register")))
                || ("PUT".equals(method) && path.equals("/api/auth/change-password"));
        if (isAuthRequest) {
            return new Rule("auth", properties.authRequestsPerMinute());
        }
        if ("POST".equals(method) && path.equals("/api/websites/upload")) {
            return new Rule("upload", properties.uploadRequestsPerMinute());
        }
        return null;
    }

    private record Rule(String group, int limitPerMinute) {
    }
}
