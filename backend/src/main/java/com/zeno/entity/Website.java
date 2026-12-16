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
 * A hosted static website. Maps to the {@code websites} table.
 *
 * <p>A user may own many websites, but the slug of a website is unique per
 * owner (enforced by {@code uk_websites_user_slug}). The owner is always taken
 * from the authenticated principal by the service layer.</p>
 */
@Entity
@Table(
        name = "websites",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_websites_user_slug",
                columnNames = {"user_id", "project_slug"}
        ),
        indexes = @Index(name = "idx_websites_user_status", columnList = "user_id, deployment_status")
)
public class Website {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, foreignKey = @ForeignKey(name = "fk_websites_user"))
    private User user;

    @Column(name = "project_name", nullable = false, length = 80)
    private String projectName;

    @Column(name = "project_slug", nullable = false, length = 80)
    private String projectSlug;

    @Column(name = "description", length = 500)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "deployment_status", nullable = false, length = 20)
    private DeploymentStatus deploymentStatus = DeploymentStatus.UPLOADING;

    /**
     * Path of the active release directory relative to the storage root
     * (for example {@code jane/portfolio/releases/v2}). Internal only: it is
     * never returned by the API.
     */
    @Column(name = "storage_path", length = 255)
    private String storagePath;

    /**
     * Entry document relative to the release directory (for example {@code index.html}).
     */
    @Column(name = "entry_file", length = 120)
    private String entryFile;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Website() {
        // Required by JPA.
    }

    public Website(User user, String projectName, String projectSlug, String description,
                   DeploymentStatus initialStatus) {
        this.user = user;
        this.projectName = projectName;
        this.projectSlug = projectSlug;
        this.description = description;
        this.deploymentStatus = initialStatus == null ? DeploymentStatus.UPLOADING : initialStatus;
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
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

    public User getUser() {
        return user;
    }

    public String getProjectName() {
        return projectName;
    }

    public void setProjectName(String projectName) {
        this.projectName = projectName;
    }

    public String getProjectSlug() {
        return projectSlug;
    }

    public void setProjectSlug(String projectSlug) {
        this.projectSlug = projectSlug;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public DeploymentStatus getDeploymentStatus() {
        return deploymentStatus;
    }

    public void setDeploymentStatus(DeploymentStatus deploymentStatus) {
        this.deploymentStatus = deploymentStatus;
    }

    public String getStoragePath() {
        return storagePath;
    }

    public void setStoragePath(String storagePath) {
        this.storagePath = storagePath;
    }

    public String getEntryFile() {
        return entryFile;
    }

    public void setEntryFile(String entryFile) {
        this.entryFile = entryFile;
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
        if (!(o instanceof Website other)) {
            return false;
        }
        return id != null && Objects.equals(id, other.id);
    }

    @Override
    public int hashCode() {
        return Website.class.hashCode();
    }

    @Override
    public String toString() {
        return "Website{id=" + id + ", projectSlug='" + projectSlug + "', deploymentStatus=" + deploymentStatus + '}';
    }
}
