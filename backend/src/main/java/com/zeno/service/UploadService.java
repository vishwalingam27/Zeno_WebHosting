package com.zeno.service;

import com.zeno.config.StorageProperties;
import com.zeno.dto.website.UploadResponse;
import com.zeno.entity.Deployment;
import com.zeno.entity.DeploymentStatus;
import com.zeno.entity.User;
import com.zeno.entity.Website;
import com.zeno.exception.ApiException;
import com.zeno.exception.BadRequestException;
import com.zeno.exception.ConflictException;
import com.zeno.exception.ErrorCodes;
import com.zeno.exception.NotFoundException;
import com.zeno.repository.DeploymentRepository;
import com.zeno.repository.UserRepository;
import com.zeno.repository.WebsiteRepository;
import com.zeno.security.AuthPrincipal;
import com.zeno.storage.StorageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.text.Normalizer;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Accepts an uploaded ZIP, creates (or re-uses) the website and its deployment
 * row, streams the archive to private staging storage and schedules the
 * asynchronous pipeline once the database transaction commits.
 */
@Service
public class UploadService {

    private static final Logger log = LoggerFactory.getLogger(UploadService.class);

    private static final Pattern SLUG_PATTERN = Pattern.compile("^[a-z0-9][a-z0-9-]{1,58}[a-z0-9]$");
    private static final String SLUG_TAKEN_MESSAGE =
            "You already have a website with that slug. Please choose another one.";

    private final WebsiteRepository websiteRepository;
    private final DeploymentRepository deploymentRepository;
    private final UserRepository userRepository;
    private final StorageService storageService;
    private final StorageProperties storageProperties;
    private final DeploymentPipeline deploymentPipeline;
    private final DeploymentStateService deploymentStateService;
    private final AuditService auditService;

    public UploadService(WebsiteRepository websiteRepository, DeploymentRepository deploymentRepository,
                         UserRepository userRepository, StorageService storageService,
                         StorageProperties storageProperties, DeploymentPipeline deploymentPipeline,
                         DeploymentStateService deploymentStateService, AuditService auditService) {
        this.websiteRepository = websiteRepository;
        this.deploymentRepository = deploymentRepository;
        this.userRepository = userRepository;
        this.storageService = storageService;
        this.storageProperties = storageProperties;
        this.deploymentPipeline = deploymentPipeline;
        this.deploymentStateService = deploymentStateService;
        this.auditService = auditService;
    }

    @Transactional
    public UploadResponse upload(AuthPrincipal principal, MultipartFile file, String projectName,
                                 String projectSlug, String description, Long websiteId, String clientIp) {
        Map<String, String> errors = validate(file, projectName, projectSlug, description, websiteId);
        if (!errors.isEmpty()) {
            throw new BadRequestException(ErrorCodes.VALIDATION_FAILED,
                    "Please correct the highlighted fields.", errors);
        }

        long maxUpload = storageProperties.maxUploadSize().toBytes();
        if (file.getSize() > maxUpload) {
            throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, ErrorCodes.PAYLOAD_TOO_LARGE,
                    "The uploaded file is too large. The maximum allowed size is "
                            + formatSize(maxUpload) + ".");
        }

        Website website;
        if (websiteId != null) {
            website = websiteRepository.findForUpdate(websiteId, principal.id())
                    .orElseThrow(() -> new NotFoundException("Website not found."));
            if (deploymentRepository.existsByWebsiteIdAndStatusIn(websiteId,
                    DeploymentStateService.IN_PROGRESS)) {
                throw new ConflictException(ErrorCodes.DEPLOYMENT_IN_PROGRESS,
                        "A deployment is already in progress for this website. Please wait for it to finish.");
            }
        } else {
            String name = projectName.trim();
            String desc = normalizeDescription(description);
            String slug;
            if (projectSlug == null || projectSlug.isBlank()) {
                slug = generateUniqueSlug(principal.id(), name);
            } else {
                slug = projectSlug.trim().toLowerCase(Locale.ROOT);
                if (websiteRepository.existsByUserIdAndProjectSlug(principal.id(), slug)) {
                    throw new ConflictException(ErrorCodes.SLUG_TAKEN, SLUG_TAKEN_MESSAGE,
                            Map.of("projectSlug", "You already have a website with that slug."));
                }
            }
            User owner = userRepository.getReferenceById(principal.id());
            website = websiteRepository.saveAndFlush(
                    new Website(owner, name, slug, desc, DeploymentStatus.UPLOADING));
        }

        int version = deploymentRepository.findMaxVersionByWebsiteId(website.getId()) + 1;
        Deployment deployment = new Deployment(website, version);
        deployment.setStatus(DeploymentStatus.UPLOADING);
        deployment = deploymentRepository.saveAndFlush(deployment);
        if (website.getDeploymentStatus() != DeploymentStatus.UPLOADING) {
            website.setDeploymentStatus(DeploymentStatus.UPLOADING);
            websiteRepository.save(website);
        }

        Long deploymentId = deployment.getId();
        Long finalWebsiteId = website.getId();
        String finalSlug = website.getProjectSlug();

        Path uploadDir = storageService.getStagingRoot().resolve("upload-" + UUID.randomUUID());
        Path zipFile = uploadDir.resolve("archive.zip");
        try {
            Files.createDirectories(uploadDir);
            copyUpload(file, zipFile, maxUpload);
        } catch (RuntimeException | IOException ex) {
            deleteQuietly(uploadDir);
            if (ex instanceof RuntimeException runtimeException) {
                throw runtimeException;
            }
            throw new IllegalStateException("Failed to store uploaded archive", ex);
        }

        auditService.uploadStarted(principal.id(), finalWebsiteId, deploymentId, clientIp);

        // The pipeline must only see the deployment after the transaction has committed.
        Runnable dispatch = () -> dispatch(finalWebsiteId, deploymentId, uploadDir, zipFile);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    dispatch.run();
                }
            });
        } else {
            dispatch.run();
        }

        return new UploadResponse(finalWebsiteId, deploymentId, version, DeploymentStatus.UPLOADING,
                "/sites/" + principal.username() + "/" + finalSlug + "/");
    }

    private Map<String, String> validate(MultipartFile file, String projectName, String projectSlug,
                                         String description, Long websiteId) {
        Map<String, String> errors = new LinkedHashMap<>();
        if (file == null || file.isEmpty()) {
            errors.put("file", "Choose a ZIP file to upload.");
        } else {
            String original = file.getOriginalFilename();
            if (original == null || !original.toLowerCase(Locale.ROOT).endsWith(".zip")) {
                errors.put("file", "Only .zip archives are accepted.");
            }
        }
        if (websiteId == null) {
            String name = projectName == null ? "" : projectName.trim();
            if (name.length() < 2 || name.length() > 80) {
                errors.put("projectName", "Project name must be between 2 and 80 characters.");
            }
            if (projectSlug != null && !projectSlug.isBlank()) {
                String normalized = projectSlug.trim().toLowerCase(Locale.ROOT);
                if (!SLUG_PATTERN.matcher(normalized).matches()) {
                    errors.put("projectSlug",
                            "Slug must be 3-60 characters using letters, numbers and hyphens, "
                                    + "starting and ending with a letter or number.");
                }
            }
            if (description != null && description.trim().length() > 500) {
                errors.put("description", "Description must be at most 500 characters.");
            }
        }
        return errors;
    }

    private void copyUpload(MultipartFile file, Path target, long maxBytes) throws IOException {
        try (InputStream in = file.getInputStream();
             OutputStream out = Files.newOutputStream(target,
                     StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            byte[] buffer = new byte[16 * 1024];
            long total = 0;
            int read;
            while ((read = in.read(buffer)) != -1) {
                total += read;
                if (total > maxBytes) {
                    throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, ErrorCodes.PAYLOAD_TOO_LARGE,
                            "The uploaded file is too large. The maximum allowed size is "
                                    + formatSize(maxBytes) + ".");
                }
                out.write(buffer, 0, read);
            }
            if (total == 0) {
                throw new BadRequestException(ErrorCodes.INVALID_UPLOAD, "The uploaded file is empty.");
            }
        }
    }

    private void dispatch(Long websiteId, Long deploymentId, Path uploadDir, Path zipFile) {
        try {
            deploymentPipeline.processAsync(deploymentId, uploadDir, zipFile);
        } catch (RuntimeException ex) {
            log.error("Could not schedule deployment {} for website {}", deploymentId, websiteId, ex);
            try {
                deploymentStateService.markFailed(deploymentId,
                        "The deployment could not be started. Please try again.");
            } catch (RuntimeException markEx) {
                log.error("Could not mark unscheduled deployment {} as FAILED", deploymentId, markEx);
            }
            deleteQuietly(uploadDir);
        }
    }

    private void deleteQuietly(Path directory) {
        if (directory == null) {
            return;
        }
        try {
            storageService.deleteRecursively(directory);
        } catch (RuntimeException ex) {
            log.warn("Could not clean staging directory: {}", ex.getMessage());
        }
    }

    private String generateUniqueSlug(Long userId, String name) {
        String base = slugify(name);
        if (!websiteRepository.existsByUserIdAndProjectSlug(userId, base)) {
            return base;
        }
        for (int i = 2; i <= 100; i++) {
            String suffix = "-" + i;
            String stem = base.length() + suffix.length() > 60
                    ? base.substring(0, 60 - suffix.length()).replaceAll("-+$", "")
                    : base;
            String candidate = stem + suffix;
            if (!websiteRepository.existsByUserIdAndProjectSlug(userId, candidate)) {
                return candidate;
            }
        }
        String seed = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        return base.substring(0, Math.min(base.length(), 40)) + "-" + seed;
    }

    /**
     * Converts a project name into a URL-safe lowercase slug. Accents are
     * removed, runs of unsupported characters become single hyphens and the
     * result always satisfies the slug validation pattern.
     */
    static String slugify(String name) {
        String normalized = Normalizer.normalize(name == null ? "" : name, Normalizer.Form.NFKD)
                .replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        if (normalized.length() > 50) {
            normalized = normalized.substring(0, 50).replaceAll("-+$", "");
        }
        if (normalized.length() < 3) {
            return "site";
        }
        return normalized;
    }

    private static String normalizeDescription(String description) {
        if (description == null) {
            return null;
        }
        String trimmed = description.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String formatSize(long bytes) {
        if (bytes % (1024L * 1024L) == 0) {
            return (bytes / (1024L * 1024L)) + " MB";
        }
        if (bytes % 1024L == 0) {
            return (bytes / 1024L) + " KB";
        }
        return bytes + " bytes";
    }
}
