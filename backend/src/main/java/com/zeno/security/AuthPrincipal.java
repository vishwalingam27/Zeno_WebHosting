package com.zeno.security;

import com.zeno.entity.User;
import com.zeno.entity.UserRole;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.Collection;
import java.util.List;

/**
 * Authenticated user attached to each request by {@link JwtAuthenticationFilter}.
 * Controllers receive it with {@code @AuthenticationPrincipal}. The user id in
 * this principal is the single source of truth for ownership checks.
 */
public record AuthPrincipal(Long id, String username, String email, String fullName, UserRole role) {

    public static AuthPrincipal from(User user) {
        return new AuthPrincipal(
                user.getId(),
                user.getUsername(),
                user.getEmail(),
                user.getFullName(),
                user.getRole());
    }

    public Collection<? extends GrantedAuthority> authorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + role.name()));
    }
}
