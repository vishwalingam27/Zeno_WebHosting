package com.zeno.dto.website;

import com.zeno.entity.DeploymentStatus;

/**
 * Polled by the upload page while a deployment runs.
 *
 * @param status           status of the latest deployment (or the website status when no deployment exists)
 * @param activeVersion    version of the currently served release, or {@code null} when nothing is live
 * @param live             {@code true} when a previously published release is being served
 * @param latestDeployment the newest deployment (may be failed while an older release stays live)
 */
public record WebsiteStatusResponse(
        Long websiteId,
        DeploymentStatus status,
        Integer activeVersion,
        boolean live,
        DeploymentResponse latestDeployment
) {
}
