package com.zeno.service;

import com.zeno.entity.Deployment;
import com.zeno.entity.DeploymentStatus;
import com.zeno.entity.Website;
import com.zeno.repository.DeploymentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Transactional state transitions of the deployment pipeline. Kept separate
 * from {@link DeploymentPipeline} so every short database transaction commits
 * on its own and the slow ZIP / filesystem work never holds a DB transaction.
 */
@Service
public class DeploymentStateService {

    private static final Logger log = LoggerFactory.getLogger(DeploymentStateService.class);

    /**
     * Statuses of a deployment that is still being processed.
     */
    public static final Set<DeploymentStatus> IN_PROGRESS = Collections.unmodifiableSet(
            EnumSet.complementOf(EnumSet.of(DeploymentStatus.PUBLISHED, DeploymentStatus.FAILED)));

    public static final String INTERRUPTED_MESSAGE =
            "The deployment was interrupted by a server restart. Please upload the archive again.";

    private static final int MAX_ERROR_LENGTH = 500;

    private final DeploymentRepository deploymentRepository;
    private final AuditService auditService;

    public DeploymentStateService(DeploymentRepository deploymentRepository, AuditService auditService) {
        this.deploymentRepository = deploymentRepository;
        this.auditService = auditService;
    }

    /**
     * Moves a deployment to the next non-terminal status and mirrors it on the
     * website. Returns a fresh context snapshot.
     */
    @Transactional
    public DeploymentContext begin(Long deploymentId, DeploymentStatus next) {
        if (!IN_PROGRESS.contains(next)) {
            throw new IllegalArgumentException("begin() requires an in-progress status, got " + next);
        }
        Deployment deployment = deploymentRepository.findByIdWithWebsiteAndUser(deploymentId)
                .orElseThrow(() -> new IllegalStateException("Deployment " + deploymentId + " no longer exists"));
        if (deployment.getStatus().isTerminal()) {
            throw new IllegalStateException("Deployment " + deploymentId + " is already " + deployment.getStatus());
        }
        DeploymentContext context = contextOf(deployment);
        DeploymentStatus previous = deployment.getStatus();
        deployment.setStatus(next);
        deployment.getWebsite().setDeploymentStatus(next);
        deploymentRepository.saveAndFlush(deployment);
        auditService.deploymentStatusChanged(context.userId(), deploymentId, previous.name(), next.name(), null);
        return context;
    }

    /**
     * Marks a deployment as FAILED with a safe, user-facing message. Never
     * overrides a deployment that already reached a terminal state. Runs in its
     * own transaction because it is also called from after-commit callbacks.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markFailed(Long deploymentId, String reason) {
        Optional<Deployment> found = deploymentRepository.findByIdWithWebsiteAndUser(deploymentId);
        if (found.isEmpty()) {
            log.warn("Cannot mark missing deployment {} as FAILED", deploymentId);
            return;
        }
        Deployment deployment = found.get();
        if (deployment.getStatus().isTerminal()) {
            log.info("Ignoring failure for deployment {}: already {}", deploymentId, deployment.getStatus());
            return;
        }
        DeploymentContext context = contextOf(deployment);
        DeploymentStatus previous = deployment.getStatus();
        String safeReason = truncate(reason == null || reason.isBlank() ? "The deployment failed." : reason);
        deployment.setStatus(DeploymentStatus.FAILED);
        deployment.setErrorMessage(safeReason);
        deployment.getWebsite().setDeploymentStatus(DeploymentStatus.FAILED);
        deploymentRepository.saveAndFlush(deployment);
        auditService.uploadFailed(context.userId(), context.websiteId(), deploymentId, safeReason, null);
        auditService.deploymentStatusChanged(context.userId(), deploymentId, previous.name(),
                DeploymentStatus.FAILED.name(), null);
    }

    /**
     * Final transaction of the pipeline: flips the deployment to PUBLISHED,
     * stores file statistics and atomically switches the website's active
     * release pointer ({@code storagePath}, {@code entryFile}).
     */
    @Transactional
    public DeploymentContext complete(Long deploymentId, String relativeStoragePath, int fileCount,
                                      long totalSize, String entryFile) {
        Deployment deployment = deploymentRepository.findByIdWithWebsiteAndUser(deploymentId)
                .orElseThrow(() -> new IllegalStateException("Deployment " + deploymentId + " no longer exists"));
        if (deployment.getStatus() != DeploymentStatus.DEPLOYING) {
            throw new IllegalStateException("Deployment " + deploymentId + " is not in DEPLOYING status");
        }
        DeploymentContext context = contextOf(deployment);
        deployment.setStatus(DeploymentStatus.PUBLISHED);
        deployment.setDeployedAt(Instant.now());
        deployment.setFileCount(fileCount);
        deployment.setTotalSize(totalSize);
        deployment.setErrorMessage(null);
        Website website = deployment.getWebsite();
        website.setStoragePath(relativeStoragePath);
        website.setEntryFile(entryFile);
        website.setDeploymentStatus(DeploymentStatus.PUBLISHED);
        deploymentRepository.saveAndFlush(deployment);
        auditService.uploadPublished(context.userId(), context.websiteId(), deploymentId, context.version(), null);
        auditService.deploymentStatusChanged(context.userId(), deploymentId, DeploymentStatus.DEPLOYING.name(),
                DeploymentStatus.PUBLISHED.name(), null);
        return context;
    }

    /**
     * Startup recovery: deployments left in a non-terminal state by a crash or
     * restart can never finish, so they are marked FAILED.
     */
    @Transactional
    public int recoverInterrupted() {
        List<Deployment> interrupted = deploymentRepository.findByStatusIn(IN_PROGRESS);
        for (Deployment deployment : interrupted) {
            DeploymentContext context = contextOf(deployment);
            DeploymentStatus previous = deployment.getStatus();
            deployment.setStatus(DeploymentStatus.FAILED);
            deployment.setErrorMessage(INTERRUPTED_MESSAGE);
            deployment.getWebsite().setDeploymentStatus(DeploymentStatus.FAILED);
            auditService.uploadFailed(context.userId(), context.websiteId(), deployment.getId(),
                    "interrupted_by_restart", null);
            auditService.deploymentStatusChanged(context.userId(), deployment.getId(), previous.name(),
                    DeploymentStatus.FAILED.name(), null);
        }
        if (!interrupted.isEmpty()) {
            deploymentRepository.saveAllAndFlush(interrupted);
        }
        return interrupted.size();
    }

    private static DeploymentContext contextOf(Deployment deployment) {
        Website website = deployment.getWebsite();
        return new DeploymentContext(
                deployment.getId(),
                website.getId(),
                website.getUser().getId(),
                website.getUser().getUsername(),
                website.getProjectSlug(),
                deployment.getDeploymentVersion());
    }

    private static String truncate(String value) {
        return value.length() <= MAX_ERROR_LENGTH ? value : value.substring(0, MAX_ERROR_LENGTH - 3) + "...";
    }
}
