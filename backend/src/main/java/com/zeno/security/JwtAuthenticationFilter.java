package com.zeno.security;

import com.zeno.entity.User;
import com.zeno.repository.UserRepository;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Reads {@code Authorization: Bearer <jwt>} and, when the token is valid,
 * unrevoked and matches the user's current token version, authenticates the
 * request with an {@link AuthPrincipal}.
 *
 * <p>Invalid tokens never raise an error here: the request simply stays
 * anonymous. Protected endpoints then answer 401 through the entry point, while
 * public endpoints remain reachable.</p>
 */
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String BEARER_SCHEME = "Bearer ";

    private final JwtService jwtService;
    private final TokenRevocationStore tokenRevocationStore;
    private final UserRepository userRepository;

    public JwtAuthenticationFilter(JwtService jwtService, TokenRevocationStore tokenRevocationStore,
                                   UserRepository userRepository) {
        this.jwtService = jwtService;
        this.tokenRevocationStore = tokenRevocationStore;
        this.userRepository = userRepository;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header != null
                && header.regionMatches(true, 0, BEARER_SCHEME, 0, BEARER_SCHEME.length())
                && SecurityContextHolder.getContext().getAuthentication() == null) {
            String token = header.substring(BEARER_SCHEME.length()).trim();
            authenticate(token, request);
        }
        filterChain.doFilter(request, response);
    }

    private void authenticate(String token, HttpServletRequest request) {
        try {
            JwtService.ParsedToken parsed = jwtService.parseToken(token);
            if (tokenRevocationStore.isRevoked(parsed.jti())) {
                return;
            }
            User user = userRepository.findById(parsed.userId()).orElse(null);
            if (user == null || user.getTokenVersion() != parsed.tokenVersion()) {
                // Deleted account or a token issued before the last password change.
                return;
            }
            AuthPrincipal principal = AuthPrincipal.from(user);
            UsernamePasswordAuthenticationToken authentication =
                    new UsernamePasswordAuthenticationToken(principal, null, principal.authorities());
            authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
            SecurityContextHolder.getContext().setAuthentication(authentication);
        } catch (JwtException | IllegalArgumentException ex) {
            SecurityContextHolder.clearContext();
        }
    }
}
