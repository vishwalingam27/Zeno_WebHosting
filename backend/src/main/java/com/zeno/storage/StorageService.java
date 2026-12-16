package com.zeno.storage;

import com.zeno.config.StorageProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.Iterator;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Owns the on-disk storage layout and guarantees that every path is confined
 * to the configured storage root.
 *
 * <pre>
 * &lt;root&gt;/&lt;username&gt;/&lt;project-slug&gt;/releases/v&lt;version&gt;/...
 * </pre>
 *
 * <p>All paths derived from user input pass through {@link #requireSafeSegment(String)}
 * and every resolved path is checked with {@link Path#startsWith(Path)} so a
 * malicious username or slug can never escape the root.</p>
 */
@Service
public class StorageService {

    private static final Logger log = LoggerFactory.getLogger(StorageService.class);
    private static final int DELETE_ATTEMPTS = 5;

    private final Path root;
    private final Path stagingRoot;

    public StorageService(StorageProperties properties) {
        this.root = Path.of(properties.root()).toAbsolutePath().normalize();
        this.stagingRoot = Path.of(properties.stagingRoot()).toAbsolutePath().normalize();
        try {
            Files.createDirectories(root);
            Files.createDirectories(stagingRoot);
        } catch (IOException ex) {
            throw new UncheckedIOException("Failed to initialise storage directories", ex);
        }
        log.info("Storage root: {} (staging: {})", root, stagingRoot);
    }

    public Path getRoot() {
        return root;
    }

    public Path getStagingRoot() {
        return stagingRoot;
    }

    /**
     * Directory that contains all releases of a website.
     */
    public Path websiteRoot(String username, String slug) {
        Path websiteDir = root.resolve(requireSafeSegment(username)).resolve(requireSafeSegment(slug)).normalize();
        return requireInsideRoot(websiteDir);
    }

    /**
     * Directory of one immutable release: {@code <username>/<slug>/releases/v<version>}.
     */
    public Path releaseDirectory(String username, String slug, int version) {
        if (version < 1) {
            throw new IllegalArgumentException("Release version must be positive");
        }
        Path releaseDir = websiteRoot(username, slug).resolve("releases").resolve("v" + version).normalize();
        return requireInsideRoot(releaseDir);
    }

    /**
     * Converts a release directory under the storage root into the relative
     * storage path persisted on the website entity (always forward slashes).
     */
    public String toRelativeStoragePath(Path directory) {
        Path normalized = requireInsideRoot(directory.toAbsolutePath().normalize());
        return root.relativize(normalized).toString().replace('\\', '/');
    }

    /**
     * Resolves a persisted relative storage path back to an absolute path and
     * verifies that it stays inside the storage root.
     */
    public Path resolveStoragePath(String relativePath) {
        if (relativePath == null || relativePath.isBlank()) {
            throw new IllegalArgumentException("Storage path must not be blank");
        }
        if (relativePath.startsWith("/") || relativePath.startsWith("\\") || relativePath.contains(":")) {
            throw new IllegalArgumentException("Storage path must be relative");
        }
        Path resolved = root.resolve(relativePath).normalize();
        if (!resolved.startsWith(root)) {
            throw new IllegalArgumentException("Storage path escapes the storage root");
        }
        return resolved;
    }

    /**
     * Rewrites a stored relative path when a website's slug changes.
     */
    public String relocateStoragePath(String relativePath, String username, String oldSlug, String newSlug) {
        if (relativePath == null) {
            return null;
        }
        String oldPrefix = requireSafeSegment(username) + "/" + requireSafeSegment(oldSlug) + "/";
        String newPrefix = requireSafeSegment(username) + "/" + requireSafeSegment(newSlug) + "/";
        if (relativePath.startsWith(oldPrefix)) {
            return newPrefix + relativePath.substring(oldPrefix.length());
        }
        return relativePath;
    }

    /**
     * Moves the whole website directory when the project slug is renamed.
     *
     * @return {@code true} when a directory existed and was moved
     */
    public boolean moveWebsiteTree(String username, String oldSlug, String newSlug) {
        if (oldSlug.equals(newSlug)) {
            return false;
        }
        Path source = websiteRoot(username, oldSlug);
        Path target = websiteRoot(username, newSlug);
        if (!Files.exists(source)) {
            return false;
        }
        try {
            if (Files.exists(target)) {
                // The target slug is not referenced by any website row, so any leftover
                // directory is stale residue. Remove it before the move.
                log.warn("Replacing stale storage directory while renaming website slug to {}", newSlug);
                deleteRecursively(target);
            }
            Files.createDirectories(target.getParent());
            try {
                Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(source, target);
            }
            return true;
        } catch (IOException ex) {
            throw new UncheckedIOException("Failed to move website storage directory", ex);
        }
    }

    /**
     * Deletes the complete storage tree of a website (all releases). Missing
     * directories are ignored; failures are logged and never propagate to the
     * caller because the database deletion has already been committed.
     */
    public void deleteWebsiteTree(String username, String slug) {
        try {
            deleteRecursively(websiteRoot(username, slug));
        } catch (RuntimeException ex) {
            log.warn("Failed to delete storage for website {}/{}: {}", username, slug, ex.getMessage());
        }
    }

    /**
     * Atomically moves a verified extraction directory from the staging area to
     * its final immutable release directory. Falls back to copy + delete when
     * an atomic rename is not supported (for example if staging and sites are
     * configured on different filesystems).
     */
    public void placeRelease(Path sourceDir, Path releaseDir) {
        Path source = sourceDir.toAbsolutePath().normalize();
        Path target = requireInsideRoot(releaseDir.toAbsolutePath().normalize());
        if (!source.startsWith(stagingRoot) || source.equals(stagingRoot)) {
            throw new IllegalArgumentException("Release source must be inside the staging area");
        }
        try {
            Path parent = target.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            if (Files.exists(target)) {
                log.warn("Replacing stale release directory {}", root.relativize(target));
                quarantineOrDelete(target);
            }
            try {
                Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ex) {
                try {
                    Files.move(source, target);
                } catch (IOException moveEx) {
                    copyTree(source, target);
                    deleteRecursively(source);
                }
            }
        } catch (IOException ex) {
            throw new UncheckedIOException("Failed to place release directory", ex);
        }
    }

    /**
     * Moves a stale release directory out of the serving tree in one rename
     * (so the new release can take its place immediately) and deletes it on a
     * best-effort basis. If the rename is not possible the directory is deleted
     * in place with retries. This keeps the publish path resilient against
     * transient file locks (antivirus, sync clients) on Windows.
     */
    private void quarantineOrDelete(Path stale) throws IOException {
        Path trash = stagingRoot.resolve("trash-" + UUID.randomUUID());
        try {
            Files.move(stale, trash, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException ex) {
            deleteRecursively(stale);
            return;
        }
        try {
            deleteRecursively(trash);
        } catch (RuntimeException ex) {
            // Leftover trash is removed by cleanStaging() on the next startup.
            log.warn("Stale release directory was quarantined but not deleted yet: {}", ex.getMessage());
        }
    }

    /**
     * Removes everything left inside the staging area. Only called on startup
     * (no pipeline is running) and by tests.
     */
    public void cleanStaging() {
        if (!Files.isDirectory(stagingRoot)) {
            return;
        }
        try (Stream<Path> children = Files.list(stagingRoot)) {
            children.forEach(child -> {
                try {
                    deleteRecursively(child);
                } catch (RuntimeException ex) {
                    log.warn("Failed to clean staging entry {}: {}", child.getFileName(), ex.getMessage());
                }
            });
        } catch (IOException ex) {
            log.warn("Failed to clean staging area: {}", ex.getMessage());
        }
    }

    private static void copyTree(Path source, Path target) throws IOException {
        try (Stream<Path> walk = Files.walk(source)) {
            for (Path path : walk.toList()) {
                Path destination = target.resolve(source.relativize(path).toString());
                if (Files.isDirectory(path)) {
                    Files.createDirectories(destination);
                } else {
                    Files.createDirectories(destination.getParent());
                    Files.copy(path, destination);
                }
            }
        }
    }

    /**
     * Recursively deletes a directory tree without following symbolic links.
     * Transient failures (for example a file briefly locked by antivirus or a
     * sync client on Windows) are retried a few times before giving up.
     */
    public void deleteRecursively(Path directory) {
        if (directory == null) {
            return;
        }
        Path normalized = directory.toAbsolutePath().normalize();
        if (!normalized.startsWith(root) && !normalized.startsWith(stagingRoot)) {
            throw new IllegalArgumentException("Refusing to delete a directory outside the storage area");
        }
        UncheckedIOException lastFailure = null;
        for (int attempt = 1; attempt <= DELETE_ATTEMPTS; attempt++) {
            if (!Files.exists(normalized)) {
                return;
            }
            try {
                deleteOnce(normalized);
                return;
            } catch (IOException ex) {
                lastFailure = new UncheckedIOException(ex);
                if (attempt < DELETE_ATTEMPTS) {
                    try {
                        Thread.sleep(60L * attempt);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }
        }
        throw lastFailure != null ? lastFailure : new UncheckedIOException(
                new IOException("Failed to delete " + normalized));
    }

    private static void deleteOnce(Path normalized) throws IOException {
        try (Stream<Path> walk = Files.walk(normalized)) {
            Iterator<Path> paths = walk.sorted(Comparator.reverseOrder()).iterator();
            while (paths.hasNext()) {
                Files.deleteIfExists(paths.next());
            }
        }
    }

    /**
     * Validates a single path segment (username or slug) taken from request or
     * database data before it is used in a filesystem path.
     */
    public static String requireSafeSegment(String segment) {
        if (segment == null || segment.isBlank()
                || segment.equals(".") || segment.equals("..")
                || segment.contains("/") || segment.contains("\\")
                || segment.indexOf('\0') >= 0 || segment.contains(":")) {
            throw new IllegalArgumentException("Unsafe path segment");
        }
        return segment;
    }

    private Path requireInsideRoot(Path normalized) {
        if (!normalized.startsWith(root)) {
            throw new IllegalArgumentException("Path escapes the storage root");
        }
        return normalized;
    }
}
