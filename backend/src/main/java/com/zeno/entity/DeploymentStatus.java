package com.zeno.entity;

/**
 * Lifecycle of a deployment. A deployment moves forward through
 * {@code UPLOADING -> VALIDATING -> EXTRACTING -> DEPLOYING -> PUBLISHED}
 * and may end in {@code FAILED} at any step.
 */
public enum DeploymentStatus {
    UPLOADING,
    VALIDATING,
    EXTRACTING,
    DEPLOYING,
    PUBLISHED,
    FAILED;

    /**
     * @return {@code true} when no further transition will happen without a new upload
     */
    public boolean isTerminal() {
        return this == PUBLISHED || this == FAILED;
    }
}
