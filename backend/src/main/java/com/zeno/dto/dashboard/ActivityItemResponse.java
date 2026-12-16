package com.zeno.dto.dashboard;

import com.zeno.entity.Deployment;
import com.zeno.entity.DeploymentStatus;

import java.time.Instant;

/**
 * One entry of the recent-deployment activity feed on the dashboard.
 */
public record ActivityItemResponse(
        Long deploymentId,
        Long websiteId,
        String projectName,
        String projectSlug,
        Integer version,
        DeploymentStatus status,
        Instant uploadedAt,
        Instant deployedAt
) {

    public static ActivityItemResponse from(Deployment deployment) {
        return new ActivityItemResponse(
                deployment.getId(),
                deployment.getWebsite().getId(),
                deployment.getWebsite().getProjectName(),
                deployment.getWebsite().getProjectSlug(),
                deployment.getDeploymentVersion(),
                deployment.getStatus(),
                deployment.getUploadedAt(),
                deployment.getDeployedAt());
    }
}
