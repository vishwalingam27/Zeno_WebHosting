package com.zeno.dto.website;

import com.zeno.entity.DeploymentStatus;

/**
 * Returned with {@code 202 Accepted} as soon as an upload has been stored and a
 * deployment row created. The actual pipeline runs asynchronously; clients poll
 * {@code GET /api/websites/{id}/status}.
 */
public record UploadResponse(
        Long websiteId,
        Long deploymentId,
        Integer deploymentVersion,
        DeploymentStatus status,
        String url
) {
}
