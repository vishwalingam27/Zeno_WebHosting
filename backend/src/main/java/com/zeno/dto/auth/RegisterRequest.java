package com.zeno.dto.auth;

import com.zeno.validation.ValidPassword;
import com.zeno.validation.ValidUsername;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Registration payload. Confirmation of the password is a frontend concern;
 * the backend only ever receives the password itself.
 */
public record RegisterRequest(
        @NotBlank(message = "Full name is required")
        @Size(min = 2, max = 100, message = "Full name must be between 2 and 100 characters")
        @Pattern(
                regexp = "^[\\p{L}\\p{M}][\\p{L}\\p{M} .'\\-]*$",
                message = "Full name may only contain letters, spaces, apostrophes, hyphens and periods")
        String fullName,

        @NotBlank(message = "Username is required")
        @ValidUsername
        String username,

        @NotBlank(message = "Email is required")
        @Email(message = "Enter a valid email address")
        @Size(max = 254, message = "Email must be at most 254 characters")
        String email,

        @NotBlank(message = "Password is required")
        @ValidPassword
        String password
) {
}
