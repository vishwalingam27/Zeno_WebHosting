package com.zeno.dto.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Login payload. {@code identifier} may be either the username or the email address.
 */
public record LoginRequest(
        @NotBlank(message = "Enter your email or username")
        @Size(max = 254, message = "Email or username is too long")
        String identifier,

        @NotBlank(message = "Password is required")
        @Size(max = 128, message = "Password is too long")
        String password
) {
}
