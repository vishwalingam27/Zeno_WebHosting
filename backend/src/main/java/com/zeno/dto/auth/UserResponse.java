package com.zeno.dto.auth;

import com.zeno.entity.User;

import java.time.Instant;

/**
 * Public representation of an account. Deliberately has no password field.
 */
public record UserResponse(Long id, String username, String fullName, String email, String role,
                           Instant createdAt) {

    public static UserResponse from(User user) {
        return new UserResponse(
                user.getId(),
                user.getUsername(),
                user.getFullName(),
                user.getEmail(),
                user.getRole().name(),
                user.getCreatedAt());
    }
}
