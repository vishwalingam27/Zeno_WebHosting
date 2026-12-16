package com.zeno.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;
import java.util.Objects;

/**
 * One upload attempt (release) of a website. Maps to the {@code deployments} table.
 *
 * <p>Versions start at 1 and increase by one per upload for the same website.
 * The deployment is only marked {@link DeploymentStatus#PUBLISHED} after
 * validation, extraction and metadata persistence have all succeeded.</p>
 */
@Entity
@Table(
        name = "deployments",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_deployments_website_version",
                columnNames = {"website_id", "deployment_version"}
        ),
        indexes = {
                @Index(name = "idx_deployments_status", columnList = "status"),
                @Index(name = "idx_deployments_uploaded_at", columnList = "uploaded_at")
        }
)
public class Deployment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "website_id", nullable = false, foreignKey = @ForeignKey(name = "fk_deployments_website"))
    private Website website;

    @Column(name = "deployment_version", nullable = false)
    private Integer deploymentVersion;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private DeploymentStatus status = DeploymentStatus.UPLOADING;

    @Column(name = "uploaded_at", nullable = false)
    private Instant uploadedAt;

    @Column(name = "deployed_at")
    private Instant deployedAt;

    @Column(name = "file_count", nullable = false)
    private Integer fileCount = 0;

    /**
     * Total uncompressed size of the release in bytes.
     */
    @Column(name = "total_size", nullable = false)
    private Long totalSize = 0L;

    /**
     * Safe, user-facing explanation when {@link #status} is FAILED.
     * Never contains stack traces or filesystem paths.
     */
    @Column(name = "error_message", length = 500)
    private String errorMessage;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Deployment() {
        // Required by JPA.
    }

    public Deployment(Website website, int deploymentVersion) {
        this.website = website;
        this.deploymentVersion = deploymentVersion;
        this.uploadedAt = Instant.now();
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        if (this.uploadedAt == null) {
            this.uploadedAt = now;
        }
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public Website getWebsite() {
        return website;
    }

    public Integer getDeploymentVersion() {
        return deploymentVersion;
    }

    public DeploymentStatus getStatus() {
        return status;
    }

    public void setStatus(DeploymentStatus status) {
        this.status = status;
    }

    public Instant getUploadedAt() {
        return uploadedAt;
    }

    public Instant getDeployedAt() {
        return deployedAt;
    }

    public void setDeployedAt(Instant deployedAt) {
        this.deployedAt = deployedAt;
    }

    public Integer getFileCount() {
        return fileCount;
    }

    public void setFileCount(Integer fileCount) {
        this.fileCount = fileCount;
    }

    public Long getTotalSize() {
        return totalSize;
    }

    public void setTotalSize(Long totalSize) {
        this.totalSize = totalSize;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Deployment other)) {
            return false;
        }
        return id != null && Objects.equals(id, other.id);
    }

    @Override
    public int hashCode() {
        return Deployment.class.hashCode();
    }

    @Override
    public String toString() {
        return "Deployment{id=" + id + ", deploymentVersion=" + deploymentVersion + ", status=" + status + '}';
    }
}
