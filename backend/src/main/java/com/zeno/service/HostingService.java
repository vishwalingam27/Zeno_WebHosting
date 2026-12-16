package com.zeno.service;

import com.zeno.entity.Website;
import com.zeno.repository.WebsiteRepository;
import com.zeno.storage.ArchiveRules;
import com.zeno.storage.StorageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;

/**
 * Resolves public hosting URLs ({@code /sites/{username}/{slug}/{path}}) to
 * files of the active immutable release.
 *
 * <p>Security invariants: only websites with a published release are served
 * (a failed re-deployment keeps the previous release live); every requested
 * path is validated segment by segment and must resolve to a regular file
 * inside the release directory without following symbolic links; content
 * types come from an explicit allow-list.</p>
 */
@Service
public class HostingService {

    private static final Logger log = LoggerFactory.getLogger(HostingService.class);

    private static final Map<String, String> CONTENT_TYPES = Map.ofEntries(
            Map.entry("html", "text/html; charset=UTF-8"),
            Map.entry("htm", "text/html; charset=UTF-8"),
            Map.entry("css", "text/css; charset=UTF-8"),
            Map.entry("js", "text/javascript; charset=UTF-8"),
            Map.entry("mjs", "text/javascript; charset=UTF-8"),
            Map.entry("json", "application/json; charset=UTF-8"),
            Map.entry("map", "application/json; charset=UTF-8"),
            Map.entry("webmanifest", "application/manifest+json; charset=UTF-8"),
            Map.entry("txt", "text/plain; charset=UTF-8"),
            Map.entry("md", "text/markdown; charset=UTF-8"),
            Map.entry("csv", "text/csv; charset=UTF-8"),
            Map.entry("xml", "application/xml; charset=UTF-8"),
            Map.entry("yaml", "text/plain; charset=UTF-8"),
            Map.entry("yml", "text/plain; charset=UTF-8"),
            Map.entry("pdf", "application/pdf"),
            Map.entry("ico", "image/x-icon"),
            Map.entry("png", "image/png"),
            Map.entry("jpg", "image/jpeg"),
            Map.entry("jpeg", "image/jpeg"),
            Map.entry("gif", "image/gif"),
            Map.entry("webp", "image/webp"),
            Map.entry("avif", "image/avif"),
            Map.entry("svg", "image/svg+xml"),
            Map.entry("bmp", "image/bmp"),
            Map.entry("tif", "image/tiff"),
            Map.entry("tiff", "image/tiff"),
            Map.entry("woff", "font/woff"),
            Map.entry("woff2", "font/woff2"),
            Map.entry("ttf", "font/ttf"),
            Map.entry("otf", "font/otf"),
            Map.entry("eot", "application/vnd.ms-fontobject"),
            Map.entry("mp4", "video/mp4"),
            Map.entry("webm", "video/webm"),
            Map.entry("ogv", "video/ogg"),
            Map.entry("ogg", "audio/ogg"),
            Map.entry("mp3", "audio/mpeg"),
            Map.entry("wav", "audio/wav"),
            Map.entry("flac", "audio/flac"),
            Map.entry("aac", "audio/aac"),
            Map.entry("m4a", "audio/mp4"),
            Map.entry("vtt", "text/vtt; charset=UTF-8"),
            Map.entry("wasm", "application/wasm"));

    private final WebsiteRepository websiteRepository;
    private final StorageService storageService;

    public HostingService(WebsiteRepository websiteRepository, StorageService storageService) {
        this.websiteRepository = websiteRepository;
        this.storageService = storageService;
    }

    /**
     * A resolved file ready to be streamed by the hosting controller.
     */
    public record HostedFile(Path path, String contentType) {
    }

    /**
     * Resolves a request path against the website's active release.
     *
     * @param rawPath path after {@code /sites/{username}/{slug}/} as provided by
     *                Spring MVC (may be empty, may start with a slash)
     * @return the file to serve, or empty when the caller must receive a plain 404
     */
    @Transactional(readOnly = true)
    public Optional<HostedFile> resolve(String username, String projectSlug, String rawPath) {
        Optional<Website> found = websiteRepository.findByUser_UsernameAndProjectSlug(username, projectSlug);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        Website website = found.get();
        String storagePath = website.getStoragePath();
        if (storagePath == null || storagePath.isBlank()) {
            return Optional.empty();
        }
        Path releaseDir;
        try {
            releaseDir = storageService.resolveStoragePath(storagePath);
        } catch (IllegalArgumentException ex) {
            log.warn("Website {} has an invalid storage path", website.getId());
            return Optional.empty();
        }
        if (!Files.isDirectory(releaseDir, LinkOption.NOFOLLOW_LINKS)) {
            return Optional.empty();
        }

        String entryFile = website.getEntryFile() == null || website.getEntryFile().isBlank()
                ? "index.html"
                : website.getEntryFile();

        String path = rawPath == null ? "" : rawPath;
        while (path.startsWith("/")) {
            path = path.substring(1);
        }
        boolean directoryRequest = path.isEmpty() || path.endsWith("/");
        if (directoryRequest && !path.isEmpty()) {
            path = path.substring(0, path.length() - 1);
        }

        Path target;
        boolean directory;
        if (path.isEmpty()) {
            target = releaseDir;
            directory = true;
        } else {
            if (!isSafeRequestPath(path)) {
                return Optional.empty();
            }
            target = releaseDir.resolve(path).normalize();
            if (!target.startsWith(releaseDir) || target.equals(releaseDir)) {
                return Optional.empty();
            }
            directory = directoryRequest || Files.isDirectory(target, LinkOption.NOFOLLOW_LINKS);
        }

        try {
            if (directory) {
                boolean isRoot = target.equals(releaseDir);
                Optional<Path> index = findDirectoryIndex(target, isRoot ? entryFile : null);
                if (index.isEmpty()) {
                    return Optional.empty();
                }
                target = index.get();
            }
            if (!Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) {
                return Optional.empty();
            }
            // Final confinement check after resolving any directory index.
            Path realRelease = releaseDir.toRealPath();
            Path realTarget = target.toRealPath();
            if (!realTarget.startsWith(realRelease)) {
                return Optional.empty();
            }
        } catch (IOException ex) {
            return Optional.empty();
        }

        String extension = ArchiveRules.extensionOf(target.getFileName().toString());
        String contentType = extension == null
                ? "application/octet-stream"
                : CONTENT_TYPES.getOrDefault(extension, "application/octet-stream");
        return Optional.of(new HostedFile(target, contentType));
    }

    /**
     * Finds the index document of a directory: the website's entry file for
     * the release root, otherwise a regular file named {@code index.html}
     * (case-insensitive) directly inside that directory.
     */
    private static Optional<Path> findDirectoryIndex(Path directory, String rootEntryName) throws IOException {
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
            return Optional.empty();
        }
        if (rootEntryName != null) {
            Path entry = directory.resolve(rootEntryName).normalize();
            if (entry.startsWith(directory) && Files.isRegularFile(entry, LinkOption.NOFOLLOW_LINKS)) {
                return Optional.of(entry);
            }
        }
        try (java.util.stream.Stream<Path> children = Files.list(directory)) {
            return children
                    .filter(child -> child.getFileName().toString().equalsIgnoreCase("index.html"))
                    .filter(child -> Files.isRegularFile(child, LinkOption.NOFOLLOW_LINKS))
                    .findFirst();
        }
    }

    /**
     * Segment-by-segment validation of a public request path: no empty, dot or
     * dot-dot segments, no backslashes, colons or control characters. Percent
     * signs are not expected here because Spring MVC has already decoded the
     * request path; a remaining one is treated as a literal file name character.
     */
    static boolean isSafeRequestPath(String path) {
        if (path.length() > 1024) {
            return false;
        }
        for (int i = 0; i < path.length(); i++) {
            char c = path.charAt(i);
            if (c < 0x20 || c == 0x7F || c == '\\' || c == ':') {
                return false;
            }
        }
        String[] segments = path.split("/", -1);
        for (String segment : segments) {
            if (segment.isEmpty() || segment.equals(".") || segment.equals("..")) {
                return false;
            }
        }
        return true;
    }
}
