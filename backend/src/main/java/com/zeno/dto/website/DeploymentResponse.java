package com.zeno.dto.website;

import com.zeno.entity.Deployment;
import com.zeno.entity.DeploymentStatus;

import java.time.Instant;

/**
 * Public view of one deployment (release) of a website.
 *
 * @param active {@code true} when this deployment is the release currently being served
 */
public record DeploymentResponse(
        Long id,
        Integer deploymentVersion,
        DeploymentStatus status,
        Instant uploadedAt,
        Instant deployedAt,
        Integer fileCount,
        Long totalSize,
        String errorMessage,
        boolean active
) {

    public static DeploymentResponse from(Deployment deployment, boolean active) {
        return new DeploymentResponse(
                deployment.getId(),
                deployment.getDeploymentVersion(),
                deployment.getStatus(),
                deployment.getUploadedAt(),
                deployment.getDeployedAt(),
                deployment.getFileCount(),
                deployment.getTotalSize(),
                deployment.getErrorMessage(),
                active);
    }
}
