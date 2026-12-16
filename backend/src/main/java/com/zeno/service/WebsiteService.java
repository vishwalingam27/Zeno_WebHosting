package com.zeno.service;

import com.zeno.dto.common.PageResponse;
import com.zeno.dto.dashboard.ActivityItemResponse;
import com.zeno.dto.dashboard.DashboardResponse;
import com.zeno.dto.website.DeploymentResponse;
import com.zeno.dto.website.UpdateWebsiteRequest;
import com.zeno.dto.website.WebsiteResponse;
import com.zeno.dto.website.WebsiteStatusResponse;
import com.zeno.entity.Deployment;
import com.zeno.entity.DeploymentStatus;
import com.zeno.entity.Website;
import com.zeno.exception.BadRequestException;
import com.zeno.exception.ConflictException;
import com.zeno.exception.ErrorCodes;
import com.zeno.exception.NotFoundException;
import com.zeno.repository.DeploymentRepository;
import com.zeno.repository.WebsiteRepository;
import com.zeno.repository.WebsiteSpecifications;
import com.zeno.security.AuthPrincipal;
import com.zeno.storage.StorageService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Website management use cases. Every operation takes the caller's identity
 * from {@link AuthPrincipal}; a website owned by somebody else is reported as
 * not found.
 */
@Service
public class WebsiteService {

    public static final int MAX_PAGE_SIZE = 50;
    public static final int DEFAULT_PAGE_SIZE = 12;
    private static final int DASHBOARD_RECENT_LIMIT = 5;

    private static final Map<String, String> SORT_FIELDS = Map.ofEntries(
            Map.entry("updatedat", "updatedAt"),
            Map.entry("createdat", "createdAt"),
            Map.entry("projectname", "projectName"),
            Map.entry("name", "projectName"),
            Map.entry("projectslug", "projectSlug"),
            Map.entry("slug", "projectSlug"),
            Map.entry("deploymentstatus", "deploymentStatus"),
            Map.entry("status", "deploymentStatus"));

    private final WebsiteRepository websiteRepository;
    private final DeploymentRepository deploymentRepository;
    private final StorageService storageService;
    private final AuditService auditService;

    public WebsiteService(WebsiteRepository websiteRepository, DeploymentRepository deploymentRepository,
                          StorageService storageService, AuditService auditService) {
        this.websiteRepository = websiteRepository;
        this.deploymentRepository = deploymentRepository;
        this.storageService = storageService;
        this.auditService = auditService;
    }

    // ------------------------------------------------------------------ list

    @Transactional(readOnly = true)
    public PageResponse<WebsiteResponse> listWebsites(AuthPrincipal principal, int page, int size,
                                                      String search, String status, String sort) {
        int safePage = Math.max(0, page);
        int safeSize = size <= 0 ? DEFAULT_PAGE_SIZE : Math.min(size, MAX_PAGE_SIZE);
        if (search != null && search.length() > 100) {
            throw new BadRequestException(ErrorCodes.BAD_REQUEST, "Search term is too long.");
        }
        DeploymentStatus statusFilter = parseStatusFilter(status);
        Sort sortOrder = parseSort(sort);

        Specification<Website> spec = WebsiteSpecifications.filter(principal.id(), search, statusFilter);
        Page<Website> result = websiteRepository.findAll(spec, PageRequest.of(safePage, safeSize, sortOrder));
        String username = principal.username();
        return PageResponse.from(result, website -> WebsiteResponse.from(website, username));
    }

    // ------------------------------------------------------------------- get

    @Transactional(readOnly = true)
    public WebsiteResponse getWebsite(AuthPrincipal principal, Long websiteId) {
        Website website = loadOwnedWebsite(principal, websiteId);
        return WebsiteResponse.from(website, principal.username());
    }

    // ---------------------------------------------------------------- update

    @Transactional
    public WebsiteResponse updateWebsite(AuthPrincipal principal, Long websiteId, UpdateWebsiteRequest request,
                                         String clientIp) {
        Website website = loadOwnedWebsite(principal, websiteId);

        String name = request.projectName().trim();
        if (name.length() < 2) {
            throw new BadRequestException(ErrorCodes.VALIDATION_FAILED,
                    "Please correct the highlighted fields.",
                    Map.of("projectName", "Project name must be between 2 and 80 characters"));
        }
        String slug = request.projectSlug().trim().toLowerCase(Locale.ROOT);
        String description = normalizeDescription(request.description());
        String oldSlug = website.getProjectSlug();

        if (!slug.equals(oldSlug) && websiteRepository.existsByUserIdAndProjectSlug(principal.id(), slug)) {
            throw new ConflictException(ErrorCodes.SLUG_TAKEN,
                    "You already have a website with that slug. Please choose another one.",
                    Map.of("projectSlug", "You already have a website with that slug."));
        }

        website.setProjectName(name);
        website.setDescription(description);

        if (!slug.equals(oldSlug)) {
            // Keep the storage tree in sync with the public URL. If the database
            // update fails the directory is moved back.
            boolean moved = storageService.moveWebsiteTree(principal.username(), oldSlug, slug);
            try {
                website.setProjectSlug(slug);
                if (website.getStoragePath() != null) {
                    website.setStoragePath(storageService.relocateStoragePath(
                            website.getStoragePath(), principal.username(), oldSlug, slug));
                }
                websiteRepository.saveAndFlush(website);
            } catch (RuntimeException ex) {
                if (moved) {
                    try {
                        storageService.moveWebsiteTree(principal.username(), slug, oldSlug);
                    } catch (RuntimeException rollbackEx) {
                        ex.addSuppressed(rollbackEx);
                    }
                }
                throw ex;
            }
        } else {
            websiteRepository.saveAndFlush(website);
        }

        auditService.websiteUpdated(principal.id(), website.getId(), clientIp);
        return WebsiteResponse.from(website, principal.username());
    }

    // ---------------------------------------------------------------- delete

    @Transactional
    public void deleteWebsite(AuthPrincipal principal, Long websiteId, String clientIp) {
        Website website = loadOwnedWebsite(principal, websiteId);
        String username = principal.username();
        String slug = website.getProjectSlug();

        // Foreign keys are RESTRICT, so deployments are removed explicitly first.
        // Both statements run in the same transaction.
        deploymentRepository.deleteAllByWebsiteId(websiteId);
        websiteRepository.deleteById(websiteId);
        websiteRepository.flush();

        String finalUsername = username;
        String finalSlug = slug;
        Runnable deleteFiles = () -> storageService.deleteWebsiteTree(finalUsername, finalSlug);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    deleteFiles.run();
                }
            });
        } else {
            deleteFiles.run();
        }

        auditService.websiteDeleted(principal.id(), websiteId, clientIp);
    }

    // ----------------------------------------------------------- deployments

    @Transactional(readOnly = true)
    public List<DeploymentResponse> listDeployments(AuthPrincipal principal, Long websiteId) {
        Website website = loadOwnedWebsite(principal, websiteId);
        Long activeId = deploymentRepository
                .findFirstByWebsiteIdAndStatusOrderByDeploymentVersionDesc(websiteId, DeploymentStatus.PUBLISHED)
                .map((Deployment deployment) -> deployment.getId())
                .orElse(null);
        return deploymentRepository.findByWebsiteIdOrderByDeploymentVersionDesc(website.getId()).stream()
                .map(deployment -> DeploymentResponse.from(deployment, deployment.getId().equals(activeId)))
                .toList();
    }

    // ---------------------------------------------------------------- status

    @Transactional(readOnly = true)
    public WebsiteStatusResponse getStatus(AuthPrincipal principal, Long websiteId) {
        Website website = loadOwnedWebsite(principal, websiteId);
        Optional<Deployment> latest = deploymentRepository.findFirstByWebsiteIdOrderByDeploymentVersionDesc(websiteId);
        Optional<Deployment> active = deploymentRepository
                .findFirstByWebsiteIdAndStatusOrderByDeploymentVersionDesc(websiteId, DeploymentStatus.PUBLISHED);

        Integer activeVersion = active.map(Deployment::getDeploymentVersion).orElse(null);
        Long activeId = active.map((Deployment deployment) -> deployment.getId()).orElse(null);
        boolean live = website.getStoragePath() != null && activeVersion != null;

        DeploymentStatus status = latest.map(Deployment::getStatus).orElse(website.getDeploymentStatus());
        DeploymentResponse latestResponse = latest
                .map(deployment -> DeploymentResponse.from(deployment, deployment.getId().equals(activeId)))
                .orElse(null);

        return new WebsiteStatusResponse(websiteId, status, activeVersion, live, latestResponse);
    }

    // ------------------------------------------------------------- dashboard

    @Transactional(readOnly = true)
    public DashboardResponse getDashboard(AuthPrincipal principal) {
        Long userId = principal.id();
        long total = websiteRepository.countByUserId(userId);
        long published = websiteRepository.countByUserIdAndDeploymentStatus(userId, DeploymentStatus.PUBLISHED);
        long failed = websiteRepository.countByUserIdAndDeploymentStatus(userId, DeploymentStatus.FAILED);
        long inProgress = Math.max(0, total - published - failed);

        List<ActivityItemResponse> recent = deploymentRepository
                .findRecentByOwner(userId, PageRequest.of(0, DASHBOARD_RECENT_LIMIT))
                .stream()
                .map(ActivityItemResponse::from)
                .toList();

        return new DashboardResponse(total, published, failed, inProgress, recent);
    }

    // --------------------------------------------------------------- helpers

    private Website loadOwnedWebsite(AuthPrincipal principal, Long websiteId) {
        return websiteRepository.findByIdAndUserId(websiteId, principal.id())
                .orElseThrow(() -> new NotFoundException("Website not found."));
    }

    private static String normalizeDescription(String description) {
        if (description == null) {
            return null;
        }
        String trimmed = description.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    static DeploymentStatus parseStatusFilter(String status) {
        if (status == null || status.isBlank() || status.trim().equalsIgnoreCase("ALL")) {
            return null;
        }
        try {
            return DeploymentStatus.valueOf(status.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new BadRequestException(ErrorCodes.BAD_REQUEST, "Invalid status filter.");
        }
    }

    static Sort parseSort(String sort) {
        if (sort == null || sort.isBlank()) {
            return Sort.by(Sort.Direction.DESC, "updatedAt").and(Sort.by(Sort.Direction.DESC, "id"));
        }
        String[] parts = sort.split(",", -1);
        if (parts.length > 2) {
            throw new BadRequestException(ErrorCodes.BAD_REQUEST, "Invalid sort parameter.");
        }
        String field = SORT_FIELDS.get(parts[0].trim().toLowerCase(Locale.ROOT));
        if (field == null) {
            throw new BadRequestException(ErrorCodes.BAD_REQUEST, "Invalid sort parameter.");
        }
        Sort.Direction direction;
        if (parts.length == 2 && !parts[1].isBlank()) {
            String dir = parts[1].trim().toLowerCase(Locale.ROOT);
            if (dir.equals("asc")) {
                direction = Sort.Direction.ASC;
            } else if (dir.equals("desc")) {
                direction = Sort.Direction.DESC;
            } else {
                throw new BadRequestException(ErrorCodes.BAD_REQUEST, "Invalid sort parameter.");
            }
        } else {
            direction = Sort.Direction.DESC;
        }
        return Sort.by(direction, field).and(Sort.by(Sort.Direction.DESC, "id"));
    }
}
