package com.zeno.storage;

import com.zeno.config.StorageProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.util.unit.DataSize;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StorageServiceTest {

    @TempDir
    Path tempDir;

    private StorageService storageService;
    private Path root;
    private Path stagingRoot;

    @BeforeEach
    void setUp() {
        Path sites = tempDir.resolve("sites");
        Path tmp = tempDir.resolve("tmp");
        StorageProperties properties = new StorageProperties(
                sites.toString(), tmp.toString(),
                DataSize.ofMegabytes(10), DataSize.ofMegabytes(50), 500, 10);
        storageService = new StorageService(properties);
        root = sites.toAbsolutePath().normalize();
        stagingRoot = tmp.toAbsolutePath().normalize();
    }

    @Test
    void createsRootAndStagingDirectories() {
        assertThat(Files.isDirectory(root)).isTrue();
        assertThat(Files.isDirectory(stagingRoot)).isTrue();
        assertThat(storageService.getRoot()).isEqualTo(root);
        assertThat(storageService.getStagingRoot()).isEqualTo(stagingRoot);
    }

    @Test
    void resolvesWebsiteAndReleasePathsInsideRoot() {
        assertThat(storageService.websiteRoot("jane", "portfolio")).isEqualTo(root.resolve("jane").resolve("portfolio"));
        Path release = storageService.releaseDirectory("jane", "portfolio", 3);
        assertThat(release).isEqualTo(root.resolve("jane").resolve("portfolio").resolve("releases").resolve("v3"));
        assertThat(storageService.toRelativeStoragePath(release)).isEqualTo("jane/portfolio/releases/v3");
        assertThat(storageService.resolveStoragePath("jane/portfolio/releases/v3")).isEqualTo(release);
    }

    @Test
    void rejectsUnsafePathSegmentsAndTraversal() {
        assertThatThrownBy(() -> storageService.websiteRoot("..", "portfolio")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storageService.websiteRoot("jane/../bob", "portfolio")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storageService.websiteRoot("jane", "a\\b")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storageService.websiteRoot("jane", "a:b")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storageService.websiteRoot("jane", " ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storageService.releaseDirectory("jane", "portfolio", 0)).isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> storageService.resolveStoragePath("../outside")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storageService.resolveStoragePath("jane/../../outside")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storageService.resolveStoragePath("/etc/passwd")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storageService.resolveStoragePath("C:/Windows/system.ini")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storageService.resolveStoragePath(" ")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void movesWebsiteTreeAndRelocatesStoragePath() throws IOException {
        Path oldRelease = storageService.releaseDirectory("jane", "old-site", 1);
        Files.createDirectories(oldRelease);
        Files.writeString(oldRelease.resolve("index.html"), "<h1>Hello</h1>");

        boolean moved = storageService.moveWebsiteTree("jane", "old-site", "new-site");

        assertThat(moved).isTrue();
        assertThat(Files.exists(storageService.websiteRoot("jane", "old-site"))).isFalse();
        Path newRelease = storageService.releaseDirectory("jane", "new-site", 1);
        assertThat(Files.readString(newRelease.resolve("index.html"))).isEqualTo("<h1>Hello</h1>");
        assertThat(storageService.relocateStoragePath("jane/old-site/releases/v1", "jane", "old-site", "new-site"))
                .isEqualTo("jane/new-site/releases/v1");
        assertThat(storageService.relocateStoragePath(null, "jane", "old-site", "new-site")).isNull();
        assertThat(storageService.moveWebsiteTree("jane", "missing", "other")).isFalse();
    }

    @Test
    void moveReplacesStaleTargetDirectory() throws IOException {
        Path oldRelease = storageService.releaseDirectory("jane", "old-site", 1);
        Files.createDirectories(oldRelease);
        Files.writeString(oldRelease.resolve("index.html"), "fresh");
        Path stale = storageService.websiteRoot("jane", "new-site");
        Files.createDirectories(stale);
        Files.writeString(stale.resolve("stale.txt"), "old");

        assertThat(storageService.moveWebsiteTree("jane", "old-site", "new-site")).isTrue();

        Path moved = storageService.releaseDirectory("jane", "new-site", 1);
        assertThat(Files.readString(moved.resolve("index.html"))).isEqualTo("fresh");
        assertThat(Files.exists(storageService.websiteRoot("jane", "new-site").resolve("stale.txt"))).isFalse();
    }

    @Test
    void deleteWebsiteTreeRemovesEverythingAndIgnoresMissingDirectories() throws IOException {
        Path release1 = storageService.releaseDirectory("jane", "portfolio", 1);
        Path release2 = storageService.releaseDirectory("jane", "portfolio", 2);
        Files.createDirectories(release1.resolve("assets"));
        Files.createDirectories(release2);
        Files.writeString(release1.resolve("index.html"), "v1");
        Files.writeString(release1.resolve("assets/app.js"), "console.log(1)");
        Files.writeString(release2.resolve("index.html"), "v2");

        storageService.deleteWebsiteTree("jane", "portfolio");

        assertThat(Files.exists(storageService.websiteRoot("jane", "portfolio"))).isFalse();
        storageService.deleteWebsiteTree("jane", "portfolio"); // idempotent
    }

    @Test
    void placeReleaseMovesVerifiedStagingDirectoryIntoReleaseLayout() throws IOException {
        Path staging = stagingRoot.resolve("extract-1");
        Files.createDirectories(staging.resolve("assets"));
        Files.writeString(staging.resolve("index.html"), "<h1>Release</h1>");
        Files.writeString(staging.resolve("assets/app.js"), "console.log(1)");

        Path release = storageService.releaseDirectory("jane", "portfolio", 2);
        storageService.placeRelease(staging, release);

        assertThat(Files.exists(staging)).isFalse();
        assertThat(Files.readString(release.resolve("index.html"))).isEqualTo("<h1>Release</h1>");
        assertThat(Files.readString(release.resolve("assets/app.js"))).isEqualTo("console.log(1)");
        assertThat(storageService.toRelativeStoragePath(release)).isEqualTo("jane/portfolio/releases/v2");

        // A stale target directory is replaced rather than merged.
        Path staging2 = stagingRoot.resolve("extract-2");
        Files.createDirectories(staging2);
        Files.writeString(staging2.resolve("index.html"), "fresh");
        Files.writeString(release.resolve("stale.txt"), "old");
        storageService.placeRelease(staging2, release);
        assertThat(Files.readString(release.resolve("index.html"))).isEqualTo("fresh");
        assertThat(Files.exists(release.resolve("stale.txt"))).isFalse();
    }

    @Test
    void placeReleaseRejectsSourcesOutsideStagingAndTargetsOutsideRoot() throws IOException {
        Path outside = tempDir.resolve("outside-src");
        Files.createDirectories(outside);
        Files.writeString(outside.resolve("index.html"), "x");
        assertThatThrownBy(() -> storageService.placeRelease(outside, storageService.releaseDirectory("jane", "portfolio", 1)))
                .isInstanceOf(IllegalArgumentException.class);

        Path staging = stagingRoot.resolve("extract-ok");
        Files.createDirectories(staging);
        Files.writeString(staging.resolve("index.html"), "x");
        assertThatThrownBy(() -> storageService.placeRelease(staging, tempDir.resolve("outside-target")))
                .isInstanceOf(IllegalArgumentException.class);

        // The staging root itself cannot be "moved".
        assertThatThrownBy(() -> storageService.placeRelease(stagingRoot, storageService.releaseDirectory("jane", "portfolio", 1)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void cleanStagingRemovesLeftoverChildrenOnly() throws IOException {
        Path leftover1 = stagingRoot.resolve("upload-abc");
        Path leftover2 = stagingRoot.resolve("extract-def");
        Files.createDirectories(leftover1.resolve("nested"));
        Files.createDirectories(leftover2);
        Files.writeString(leftover1.resolve("archive.zip"), "x");
        Files.writeString(leftover2.resolve("index.html"), "y");

        storageService.cleanStaging();

        assertThat(Files.exists(leftover1)).isFalse();
        assertThat(Files.exists(leftover2)).isFalse();
        assertThat(Files.isDirectory(stagingRoot)).isTrue();
        storageService.cleanStaging(); // idempotent on an empty staging area
    }

    @Test
    void deleteRecursivelyRefusesPathsOutsideStorageArea() throws IOException {
        Path outside = tempDir.resolve("outside.txt");
        Files.writeString(outside, "keep me");

        assertThatThrownBy(() -> storageService.deleteRecursively(tempDir))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(Files.exists(outside)).isTrue();

        // Staging directories are allowed.
        Path stagingDir = stagingRoot.resolve("work-1");
        Files.createDirectories(stagingDir);
        Files.writeString(stagingDir.resolve("part.tmp"), "x");
        storageService.deleteRecursively(stagingDir);
        assertThat(Files.exists(stagingDir)).isFalse();
    }
}
