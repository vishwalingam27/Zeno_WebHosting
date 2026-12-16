package com.zeno.security;

import com.zeno.config.JwtProperties;
import com.zeno.entity.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.MalformedJwtException;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

/**
 * Issues and verifies HMAC-signed JWT access tokens.
 *
 * <p>Token claims: {@code sub} (user id), {@code username}, {@code role},
 * {@code tv} (credential generation / token version), {@code jti} (unique id for
 * revocation), {@code iss}, {@code iat}, {@code exp}. The signing key is derived
 * from {@code ZENO_JWT_SECRET}; nothing is hardcoded.</p>
 */
@Service
public class JwtService {

    static final String CLAIM_USERNAME = "username";
    static final String CLAIM_ROLE = "role";
    static final String CLAIM_TOKEN_VERSION = "tv";

    private final SecretKey signingKey;
    private final String issuer;
    private final Duration tokenTtl;
    private final Clock clock;

    @Autowired
    public JwtService(JwtProperties properties) {
        this(properties, Clock.systemUTC());
    }

    /**
     * Package-private constructor used by tests to control time.
     */
    JwtService(JwtProperties properties, Clock clock) {
        this.signingKey = Keys.hmacShaKeyFor(properties.secret().getBytes(StandardCharsets.UTF_8));
        this.issuer = properties.issuer();
        this.tokenTtl = Duration.ofMinutes(properties.accessTokenExpirationMinutes());
        this.clock = clock;
    }

    /**
     * Creates a signed access token for the given user.
     */
    public IssuedToken issueToken(User user) {
        Instant issuedAt = clock.instant();
        Instant expiresAt = issuedAt.plus(tokenTtl);
        String jti = UUID.randomUUID().toString();

        String token = Jwts.builder()
                .subject(String.valueOf(user.getId()))
                .claim(CLAIM_USERNAME, user.getUsername())
                .claim(CLAIM_ROLE, user.getRole().name())
                .claim(CLAIM_TOKEN_VERSION, user.getTokenVersion())
                .id(jti)
                .issuer(issuer)
                .issuedAt(Date.from(issuedAt))
                .expiration(Date.from(expiresAt))
                .signWith(signingKey)
                .compact();

        return new IssuedToken(token, jti, issuedAt, expiresAt);
    }

    /**
     * Verifies signature, issuer and expiration, then returns the typed claims.
     *
     * @throws JwtException if the token is malformed, tampered with, expired or from another issuer
     */
    public ParsedToken parseToken(String token) {
        Jws<Claims> jws = Jwts.parser()
                .verifyWith(signingKey)
                .requireIssuer(issuer)
                .clock(() -> Date.from(clock.instant()))
                .build()
                .parseSignedClaims(token);

        Claims claims = jws.getPayload();
        String subject = claims.getSubject();
        String username = claims.get(CLAIM_USERNAME, String.class);
        String role = claims.get(CLAIM_ROLE, String.class);
        Integer tokenVersion = claims.get(CLAIM_TOKEN_VERSION, Integer.class);
        String jti = claims.getId();
        Date issuedAt = claims.getIssuedAt();
        Date expiration = claims.getExpiration();

        if (subject == null || username == null || role == null || tokenVersion == null
                || jti == null || issuedAt == null || expiration == null) {
            throw new MalformedJwtException("Token is missing required claims");
        }

        Long userId;
        try {
            userId = Long.valueOf(subject);
        } catch (NumberFormatException ex) {
            throw new MalformedJwtException("Token subject is not a valid user id");
        }

        return new ParsedToken(
                userId,
                username,
                role,
                tokenVersion,
                jti,
                issuedAt.toInstant(),
                expiration.toInstant());
    }

    public Duration getTokenTtl() {
        return tokenTtl;
    }

    /**
     * A freshly issued token together with the metadata needed for responses and revocation.
     */
    public record IssuedToken(String token, String jti, Instant issuedAt, Instant expiresAt) {
    }

    /**
     * Verified token claims.
     */
    public record ParsedToken(Long userId, String username, String role, int tokenVersion,
                              String jti, Instant issuedAt, Instant expiresAt) {
    }
}
