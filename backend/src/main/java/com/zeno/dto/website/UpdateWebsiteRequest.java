package com.zeno.dto.website;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Payload for renaming a website and changing its slug or description.
 */
public record UpdateWebsiteRequest(
        @NotBlank(message = "Project name is required")
        @Size(min = 2, max = 80, message = "Project name must be between 2 and 80 characters")
        String projectName,

        @NotBlank(message = "Project slug is required")
        @Pattern(
                regexp = "^[A-Za-z0-9][A-Za-z0-9-]{1,58}[A-Za-z0-9]$",
                message = "Slug must be 3-60 characters using letters, numbers and hyphens, starting and ending with a letter or number")
        String projectSlug,

        @Size(max = 500, message = "Description must be at most 500 characters")
        String description
) {
}
