package com.zeno.repository;

import com.zeno.entity.Deployment;
import com.zeno.entity.DeploymentStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Persistence access for {@link Deployment} releases.
 */
public interface DeploymentRepository extends JpaRepository<Deployment, Long> {

    /**
     * Deployment history of a website, newest version first. Callers must have
     * already verified that the website belongs to the authenticated user.
     */
    List<Deployment> findByWebsiteIdOrderByDeploymentVersionDesc(Long websiteId);

    /**
     * Latest deployment of a website (highest version), used by the status endpoint.
     */
    Optional<Deployment> findFirstByWebsiteIdOrderByDeploymentVersionDesc(Long websiteId);

    /**
     * Latest deployment of a website in a given status. Used to find the active
     * published release even while a newer deployment is still in progress or failed.
     */
    Optional<Deployment> findFirstByWebsiteIdAndStatusOrderByDeploymentVersionDesc(Long websiteId,
                                                                                  DeploymentStatus status);

    /**
     * Loads a deployment with its website and owner, for the background pipeline.
     */
    @Query("""
            select d from Deployment d
            join fetch d.website w
            join fetch w.user
            where d.id = :id
            """)
    Optional<Deployment> findByIdWithWebsiteAndUser(@Param("id") Long id);

    /**
     * {@code true} while the website has a deployment that has not reached a terminal state.
     */
    boolean existsByWebsiteIdAndStatusIn(Long websiteId, Collection<DeploymentStatus> statuses);

    /**
     * Owner-safe lookup: the deployment must belong to the given website.
     */
    Optional<Deployment> findByIdAndWebsiteId(Long id, Long websiteId);

    /**
     * Next deployment version for a website (1 for the first upload).
     */
    @Query("select coalesce(max(d.deploymentVersion), 0) from Deployment d where d.website.id = :websiteId")
    int findMaxVersionByWebsiteId(@Param("websiteId") Long websiteId);

    /**
     * Most recent deployments across all websites owned by a user, for the
     * dashboard activity feed. The website is fetched in the same query to
     * avoid N+1 selects.
     */
    @Query("""
            select d from Deployment d
            join fetch d.website w
            where w.user.id = :userId
            order by d.uploadedAt desc, d.id desc
            """)
    List<Deployment> findRecentByOwner(@Param("userId") Long userId, Pageable pageable);

    long countByWebsiteUserIdAndStatus(Long userId, DeploymentStatus status);

    /**
     * Deployments that never reached a terminal state. Used on startup to mark
     * interrupted deployments as FAILED.
     */
    List<Deployment> findByStatusIn(Collection<DeploymentStatus> statuses);

    /**
     * Bulk delete of all deployments of a website. Used when a website (or an
     * abandoned website record) is removed. Clears the persistence context so
     * stale entities are not reused.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from Deployment d where d.website.id = :websiteId")
    int deleteAllByWebsiteId(@Param("websiteId") Long websiteId);
}
