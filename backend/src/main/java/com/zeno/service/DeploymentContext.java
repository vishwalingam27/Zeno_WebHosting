package com.zeno.service;

/**
 * Immutable snapshot of everything the pipeline needs to know about a
 * deployment. Reloaded from the database on every status transition so that a
 * website renamed while a deployment is queued is stored under its current
 * slug.
 */
public record DeploymentContext(
        Long deploymentId,
        Long websiteId,
        Long userId,
        String username,
        String projectSlug,
        int version
) {
}
