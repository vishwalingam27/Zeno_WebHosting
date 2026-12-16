package com.zeno.repository;

import com.zeno.entity.DeploymentStatus;
import com.zeno.entity.Website;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

/**
 * Persistence access for {@link Website} projects.
 *
 * <p>Every lookup that serves an authenticated user's request includes the
 * owner id in the query ({@code ...AndUserId}). A website that belongs to
 * somebody else is simply "not found", which prevents IDOR vulnerabilities.</p>
 */
public interface WebsiteRepository extends JpaRepository<Website, Long>, JpaSpecificationExecutor<Website> {

    /**
     * Owner-scoped lookup by primary key. The only way services load a website
     * for a user-initiated operation.
     */
    Optional<Website> findByIdAndUserId(Long id, Long userId);

    /**
     * Owner-scoped lookup that locks the website row for the duration of the
     * transaction. Used when starting a new deployment so that two uploads for
     * the same website cannot compute the same deployment version.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select w from Website w where w.id = :id and w.user.id = :userId")
    Optional<Website> findForUpdate(@Param("id") Long id, @Param("userId") Long userId);

    Optional<Website> findByUserIdAndProjectSlug(Long userId, String projectSlug);

    boolean existsByUserIdAndProjectSlug(Long userId, String projectSlug);

    /**
     * Public hosting lookup: resolve {@code /sites/{username}/{projectSlug}} to
     * the published website. The user is fetched eagerly for URL building.
     */
    @EntityGraph(attributePaths = "user")
    Optional<Website> findByUser_UsernameAndProjectSlug(String username, String projectSlug);

    long countByUserId(Long userId);

    long countByUserIdAndDeploymentStatus(Long userId, DeploymentStatus deploymentStatus);
}
