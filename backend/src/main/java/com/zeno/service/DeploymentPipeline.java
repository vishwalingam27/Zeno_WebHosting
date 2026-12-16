package com.zeno.service;

import com.zeno.config.AsyncConfig;
import com.zeno.entity.DeploymentStatus;
import com.zeno.storage.ArchiveValidationException;
import com.zeno.storage.ArchiveValidator;
import com.zeno.storage.ExtractionResult;
import com.zeno.storage.SafeZipExtractor;
import com.zeno.storage.StorageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.util.UUID;

/**
 * Executes one upload through the deployment state machine:
 *
 * <pre>
 * UPLOADING -> VALIDATING -> EXTRACTING -> DEPLOYING -> PUBLISHED
 *                                                 \-> FAILED (at any step)
 * </pre>
 *
 * <p>The pipeline never holds a database transaction while reading or writing
 * files. Staging directories are always removed in {@code finally}; a release
 * directory is only kept after the final {@code PUBLISHED} transaction has
 * committed.</p>
 */
@Service
public class DeploymentPipeline {

    private static final Logger log = LoggerFactory.getLogger(DeploymentPipeline.class);

    static final String GENERIC_FAILURE =
            "The deployment failed because of a server error. Please try again.";

    private final ArchiveValidator archiveValidator;
    private final SafeZipExtractor extractor;
    private final StorageService storageService;
    private final DeploymentStateService stateService;

    public DeploymentPipeline(ArchiveValidator archiveValidator, SafeZipExtractor extractor,
                              StorageService storageService, DeploymentStateService stateService) {
        this.archiveValidator = archiveValidator;
        this.extractor = extractor;
        this.storageService = storageService;
        this.stateService = stateService;
    }

    /**
     * Entry point used by the upload service after the upload transaction has
     * committed.
     */
    @Async(AsyncConfig.DEPLOYMENT_EXECUTOR)
    public void processAsync(Long deploymentId, Path uploadDir, Path zipFile) {
        process(deploymentId, uploadDir, zipFile);
    }

    /**
     * Runs the pipeline synchronously on the calling thread. Exposed for tests
     * and for recovery tooling.
     */
    public void process(Long deploymentId, Path uploadDir, Path zipFile) {
        Path extractDir = null;
        Path releaseDir = null;
        boolean published = false;
        try {
            DeploymentContext context = stateService.begin(deploymentId, DeploymentStatus.VALIDATING);
            archiveValidator.validate(zipFile);

            stateService.begin(deploymentId, DeploymentStatus.EXTRACTING);
            extractDir = storageService.getStagingRoot().resolve("extract-" + UUID.randomUUID());
            ExtractionResult extracted = extractor.extract(zipFile, extractDir);

            context = stateService.begin(deploymentId, DeploymentStatus.DEPLOYING);
            releaseDir = storageService.releaseDirectory(
                    context.username(), context.projectSlug(), context.version());
            storageService.placeRelease(extractDir, releaseDir);
            extractDir = null; // consumed by the move

            String relativePath = storageService.toRelativeStoragePath(releaseDir);
            stateService.complete(deploymentId, relativePath, extracted.fileCount(),
                    extracted.totalSize(), extracted.entryFile());
            published = true;
        } catch (ArchiveValidationException ex) {
            fail(deploymentId, ex.getMessage());
        } catch (Exception ex) {
            log.error("Deployment {} failed unexpectedly", deploymentId, ex);
            fail(deploymentId, GENERIC_FAILURE);
        } finally {
            if (!published && releaseDir != null) {
                cleanup(deploymentId, releaseDir, "failed release");
            }
            cleanup(deploymentId, extractDir, "extraction staging");
            cleanup(deploymentId, uploadDir, "upload staging");
        }
    }

    private void fail(Long deploymentId, String safeMessage) {
        try {
            stateService.markFailed(deploymentId, safeMessage);
        } catch (RuntimeException ex) {
            log.error("Could not mark deployment {} as FAILED", deploymentId, ex);
        }
    }

    private void cleanup(Long deploymentId, Path directory, String label) {
        if (directory == null) {
            return;
        }
        try {
            storageService.deleteRecursively(directory);
        } catch (RuntimeException ex) {
            log.warn("Could not remove {} directory for deployment {}: {}", label, deploymentId, ex.getMessage());
        }
    }
}
