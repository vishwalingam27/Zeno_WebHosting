package com.zeno.dto.website;

import com.zeno.entity.DeploymentStatus;
import com.zeno.entity.Website;

import java.time.Instant;

/**
 * Public representation of a website. Internal fields such as {@code storagePath}
 * are deliberately absent.
 *
 * @param url site path on the backend hosting origin ({@code /sites/<username>/<slug>/})
 */
public record WebsiteResponse(
        Long id,
        String projectName,
        String projectSlug,
        String description,
        DeploymentStatus status,
        String url,
        String entryFile,
        Instant createdAt,
        Instant updatedAt
) {

    public static WebsiteResponse from(Website website, String ownerUsername) {
        return new WebsiteResponse(
                website.getId(),
                website.getProjectName(),
                website.getProjectSlug(),
                website.getDescription(),
                website.getDeploymentStatus(),
                "/sites/" + ownerUsername + "/" + website.getProjectSlug() + "/",
                website.getEntryFile(),
                website.getCreatedAt(),
                website.getUpdatedAt());
    }
}
