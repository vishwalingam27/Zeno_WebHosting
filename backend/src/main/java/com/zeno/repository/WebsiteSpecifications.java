package com.zeno.repository;

import com.zeno.entity.DeploymentStatus;
import com.zeno.entity.Website;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Composable JPA Specifications for owner-scoped website listings.
 */
public final class WebsiteSpecifications {

    private WebsiteSpecifications() {
    }

    /**
     * Always applied: only websites owned by the authenticated user are visible.
     */
    public static Specification<Website> ownedBy(Long userId) {
        return (root, query, cb) -> cb.equal(root.get("user").get("id"), userId);
    }

    /**
     * Case-insensitive search over project name, slug and description. LIKE
     * wildcards supplied by the user are escaped so they match literally.
     */
    public static Specification<Website> search(String term) {
        if (term == null || term.isBlank()) {
            return null;
        }
        String pattern = "%" + escapeLike(term.trim().toLowerCase(Locale.ROOT)) + "%";
        return (root, query, cb) -> {
            List<Predicate> matches = new ArrayList<>();
            matches.add(cb.like(cb.lower(root.get("projectName")), pattern, '\\'));
            matches.add(cb.like(cb.lower(root.get("projectSlug")), pattern, '\\'));
            matches.add(cb.like(cb.lower(root.get("description")), pattern, '\\'));
            return cb.or(matches.toArray(Predicate[]::new));
        };
    }

    public static Specification<Website> hasStatus(DeploymentStatus status) {
        if (status == null) {
            return null;
        }
        return (root, query, cb) -> cb.equal(root.get("deploymentStatus"), status);
    }

    public static Specification<Website> filter(Long userId, String search, DeploymentStatus status) {
        Specification<Website> spec = ownedBy(userId);
        Specification<Website> searchSpec = search(search);
        if (searchSpec != null) {
            spec = spec.and(searchSpec);
        }
        Specification<Website> statusSpec = hasStatus(status);
        if (statusSpec != null) {
            spec = spec.and(statusSpec);
        }
        return spec;
    }

    static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
