package com.zeno.security;

import com.zeno.config.JwtProperties;
import com.zeno.entity.User;
import com.zeno.entity.UserRole;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.MalformedJwtException;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private static final String SECRET = "unit-test-jwt-signing-secret-0123456789abcdef";
    private static final String OTHER_SECRET = "another-unit-test-secret-0123456789abcdefgh";
    private static final Instant NOW = Instant.parse("2026-12-16T10:00:00Z");

    private final JwtProperties properties = new JwtProperties(SECRET, "zeno", 30);

    private JwtService serviceAt(Instant instant) {
        return new JwtService(properties, Clock.fixed(instant, ZoneOffset.UTC));
    }

    private User user(long id, String username, UserRole role) {
        User user = new User(username, "Test User", username + "@example.com", "hash", role);
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }

    @Test
    void issuesAndParsesTokenWithAllClaims() {
        User user = user(42L, "jane_doe", UserRole.USER);
        user.invalidateSessions(); // token version 1

        JwtService service = serviceAt(NOW);
        JwtService.IssuedToken issued = service.issueToken(user);
        JwtService.ParsedToken parsed = service.parseToken(issued.token());

        assertThat(issued.token()).isNotBlank();
        assertThat(issued.jti()).isEqualTo(parsed.jti());
        assertThat(issued.issuedAt()).isEqualTo(NOW);
        assertThat(issued.expiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(30)));
        assertThat(parsed.userId()).isEqualTo(42L);
        assertThat(parsed.username()).isEqualTo("jane_doe");
        assertThat(parsed.role()).isEqualTo("USER");
        assertThat(parsed.tokenVersion()).isEqualTo(1);
        assertThat(parsed.issuedAt()).isEqualTo(NOW);
        assertThat(parsed.expiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(30)));
    }

    @Test
    void issuesUniqueTokenIdsForEveryToken() {
        User user = user(7L, "alice", UserRole.ADMIN);
        JwtService service = serviceAt(NOW);

        JwtService.IssuedToken first = service.issueToken(user);
        JwtService.IssuedToken second = service.issueToken(user);

        assertThat(first.jti()).isNotEqualTo(second.jti());
        assertThat(service.parseToken(second.token()).role()).isEqualTo("ADMIN");
    }

    @Test
    void rejectsExpiredToken() {
        User user = user(1L, "alice", UserRole.USER);
        String token = serviceAt(NOW).issueToken(user).token();

        JwtService later = serviceAt(NOW.plus(Duration.ofMinutes(30)).plusSeconds(1));

        assertThatThrownBy(() -> later.parseToken(token)).isInstanceOf(JwtException.class);
    }

    @Test
    void acceptsTokenExactlyAtIssuedAtAndBeforeExpiry() {
        User user = user(1L, "alice", UserRole.USER);
        String token = serviceAt(NOW).issueToken(user).token();

        JwtService almostExpired = serviceAt(NOW.plus(Duration.ofMinutes(29)).plusSeconds(59));

        assertThat(almostExpired.parseToken(token).userId()).isEqualTo(1L);
    }

    @Test
    void rejectsTamperedSignature() {
        User user = user(1L, "alice", UserRole.USER);
        JwtService service = serviceAt(NOW);
        String token = service.issueToken(user).token();

        int lastDot = token.lastIndexOf('.');
        char[] signature = token.substring(lastDot + 1).toCharArray();
        signature[5] = signature[5] == 'A' ? 'B' : 'A';
        String tampered = token.substring(0, lastDot + 1) + new String(signature);

        assertThatThrownBy(() -> service.parseToken(tampered)).isInstanceOf(JwtException.class);
    }

    @Test
    void rejectsTokenSignedWithAnotherSecret() {
        User user = user(1L, "alice", UserRole.USER);
        String foreignToken = serviceAt(NOW).issueToken(user).token();
        JwtService other = new JwtService(new JwtProperties(OTHER_SECRET, "zeno", 30),
                Clock.fixed(NOW, ZoneOffset.UTC));

        assertThatThrownBy(() -> other.parseToken(foreignToken)).isInstanceOf(JwtException.class);
    }

    @Test
    void rejectsTokenFromAnotherIssuer() {
        User user = user(1L, "alice", UserRole.USER);
        String token = serviceAt(NOW).issueToken(user).token();
        JwtService other = new JwtService(new JwtProperties(SECRET, "someone-else", 30),
                Clock.fixed(NOW, ZoneOffset.UTC));

        assertThatThrownBy(() -> other.parseToken(token)).isInstanceOf(JwtException.class);
    }

    @Test
    void rejectsTokenWithNonNumericSubject() {
        String token = Jwts.builder()
                .subject("not-a-number")
                .claim(JwtService.CLAIM_USERNAME, "alice")
                .claim(JwtService.CLAIM_ROLE, "USER")
                .claim(JwtService.CLAIM_TOKEN_VERSION, 0)
                .id("jti-1")
                .issuer("zeno")
                .issuedAt(Date.from(NOW))
                .expiration(Date.from(NOW.plusSeconds(60)))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();

        assertThatThrownBy(() -> serviceAt(NOW).parseToken(token))
                .isInstanceOf(MalformedJwtException.class);
    }

    @Test
    void rejectsTokenMissingRequiredClaims() {
        String token = Jwts.builder()
                .subject("1")
                .claim(JwtService.CLAIM_ROLE, "USER")
                .issuer("zeno")
                .issuedAt(Date.from(NOW))
                .expiration(Date.from(NOW.plusSeconds(60)))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();

        assertThatThrownBy(() -> serviceAt(NOW).parseToken(token))
                .isInstanceOf(MalformedJwtException.class);
    }
}
