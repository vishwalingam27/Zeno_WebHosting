package com.zeno.storage;

import com.zeno.config.StorageProperties;
import com.zeno.support.ZipTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.util.unit.DataSize;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.UUID;

import static com.zeno.support.ZipTestSupport.bytes;
import static com.zeno.support.ZipTestSupport.dir;
import static com.zeno.support.ZipTestSupport.mode;
import static com.zeno.support.ZipTestSupport.siteWith;
import static com.zeno.support.ZipTestSupport.streaming;
import static com.zeno.support.ZipTestSupport.text;
import static com.zeno.support.ZipTestSupport.zip;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ArchiveValidatorTest {

    @TempDir
    Path tempDir;

    private ArchiveValidator validator;

    @BeforeEach
    void setUp() {
        validator = new ArchiveValidator(limits(50L * 1024 * 1024, 500, 10));
    }

    private static StorageProperties limits(long maxExtractedBytes, int maxFiles, int maxDepth) {
        return new StorageProperties("target/test-storage/sites", "target/test-storage/tmp",
                DataSize.ofMegabytes(10), DataSize.ofBytes(maxExtractedBytes), maxFiles, maxDepth);
    }

    private Path writeZip(byte[] data) throws IOException {
        Path file = tempDir.resolve(UUID.randomUUID() + ".zip");
        Files.write(file, data);
        return file;
    }

    private String rejection(byte[] zipBytes) throws IOException {
        Path file = writeZip(zipBytes);
        try {
            validator.validate(file);
        } catch (ArchiveValidationException ex) {
            return ex.getMessage();
        }
        throw new AssertionError("Expected the archive to be rejected");
    }

    @Test
    void acceptsValidSiteSkipsJunkAndFindsIndexCaseInsensitively() throws IOException {
        byte[] zipBytes = zip(
                dir("__MACOSX"),
                text("__MACOSX/._index.html", "junk"),
                text(".DS_Store", "junk"),
                dir("css"),
                text("css/.DS_Store", "junk"),
                text("CSS/style.css", "body{}"),
                text("Index.HTML", "<h1>Hello</h1>"),
                text("Thumbs.db", "junk"));
        ValidatedArchive result = validator.validate(writeZip(zipBytes));

        assertThat(result.entryFile()).isEqualTo("Index.HTML");
        assertThat(result.files()).containsExactlyInAnyOrder("Index.HTML", "CSS/style.css");
        assertThat(result.totalSize()).isEqualTo(
                ("<h1>Hello</h1>".getBytes(StandardCharsets.UTF_8).length) + "body{}".length());
    }

    @Test
    void acceptsSimpleSite() throws IOException {
        ValidatedArchive result = validator.validate(writeZip(ZipTestSupport.simpleSite()));
        assertThat(result.entryFile()).isEqualTo("index.html");
        assertThat(result.files()).hasSize(4);
        assertThat(result.totalSize()).isPositive();
    }

    @Test
    void acceptsEntryWithoutSizeWithinLimits() throws IOException {
        ValidatedArchive result = validator.validate(writeZip(zip(
                text("index.html", "<h1>ok</h1>"),
                streaming("data.txt", "hello streaming world".getBytes(StandardCharsets.UTF_8)))));
        assertThat(result.files()).containsExactlyInAnyOrder("index.html", "data.txt");
    }

    @Test
    void rejectsUnsafePaths() throws IOException {
        for (String bad : new String[]{"../evil.html", "a/../b.html", "./index.html", "a//b.html"}) {
            String message = rejection(zip(text("index.html", "x"), text(bad, "evil")));
            assertThat(message).contains("Invalid file path in the archive").contains("traversal");
        }
        assertThat(rejection(zip(text("index.html", "x"), text("/etc/passwd.html", "evil"))))
                .contains("absolute paths are not allowed");
        assertThat(rejection(zip(text("index.html", "x"), text("C:/site/index.html", "evil"))))
                .contains("colon characters are not allowed");
        byte[] backslash = ZipTestSupport.replaceAscii(
                zip(text("index.html", "x"), text("dir/file.html", "evil")), "dir/file.html", "dir\\file.html");
        assertThat(rejection(backslash)).contains("backslash characters are not allowed");
        assertThat(rejection(zip(text("index.html", "x"), text("CON.html", "evil"))))
                .contains("reserved device names are not allowed");
        assertThat(rejection(zip(text("index.html", "x"), text("trailing.html ", "evil"))))
                .contains("must not end with a dot or a space");
        assertThat(rejection(zip(text("index.html", "x"), text("bad\u0001name.html", "evil"))))
                .contains("control characters are not allowed");
    }

    @Test
    void rejectsExcessiveDirectoryDepth() throws IOException {
        ArchiveValidator shallow = new ArchiveValidator(limits(50L * 1024 * 1024, 500, 4));
        Path tooDeep = writeZip(zip(text("index.html", "x"), text("a/b/c/d/file.html", "x")));
        assertThatThrownBy(() -> shallow.validate(tooDeep))
                .hasMessageContaining("maximum depth of 4");

        Path allowed = writeZip(zip(text("index.html", "x"), text("a/b/c/file.html", "x")));
        assertThat(shallow.validate(allowed).files()).hasSize(2);
    }

    @Test
    void rejectsSymlinksAndSpecialFiles() throws IOException {
        byte[] symlink = zip(text("index.html", "x"),
                mode("link.html", "index.html".getBytes(StandardCharsets.UTF_8), 0120777));
        assertThat(rejection(symlink)).contains("Symbolic links are not allowed");

        byte[] fifo = zip(text("index.html", "x"), mode("pipe.txt", "x".getBytes(StandardCharsets.UTF_8), 0010644));
        assertThat(rejection(fifo)).contains("Special files are not allowed");
    }

    @Test
    void rejectsNestedArchivesExecutablesAndUnsupportedExtensions() throws IOException {
        assertThat(rejection(siteWith("<h1>x</h1>", text("bundle.zip", "PK"))))
                .contains("nested archives are not allowed (.zip)");
        assertThat(rejection(siteWith("<h1>x</h1>", text("archive.tar.gz", "x"))))
                .contains("nested archives are not allowed (.gz)");
        assertThat(rejection(siteWith("<h1>x</h1>", text("run.exe", "x"))))
                .contains("executable files are not allowed (.exe)");
        assertThat(rejection(siteWith("<h1>x</h1>", text("deploy.sh", "x"))))
                .contains("executable files are not allowed (.sh)");
        assertThat(rejection(siteWith("<h1>x</h1>", text("index.php", "x"))))
                .contains("executable files are not allowed (.php)");
        assertThat(rejection(siteWith("<h1>x</h1>", text("notes.xyz", "x"))))
                .contains("unsupported file type (.xyz)");
        assertThat(rejection(siteWith("<h1>x</h1>", text("README", "x"))))
                .contains("files without an extension");
        assertThat(rejection(siteWith("<h1>x</h1>", text(".env", "SECRET=1"))))
                .contains("files without an extension");
    }

    @Test
    void rejectsExecutableContentRegardlessOfExtension() throws IOException {
        assertThat(rejection(siteWith("<h1>x</h1>", bytes("logo.png", new byte[]{'M', 'Z', (byte) 0x90, 0, 3, 0}))))
                .contains("Rejected file \"logo.png\"").contains("Windows PE");
        assertThat(rejection(siteWith("<h1>x</h1>", bytes("data.txt", new byte[]{0x7F, 'E', 'L', 'F', 1, 1, 1}))))
                .contains("ELF");
        assertThat(rejection(siteWith("<h1>x</h1>", bytes("app.js",
                new byte[]{(byte) 0xCA, (byte) 0xFE, (byte) 0xBA, (byte) 0xBE, 0, 0, 0, 52}))))
                .contains("Mach-O or Java class");
        assertThat(rejection(siteWith("<h1>x</h1>", bytes("app.js",
                new byte[]{(byte) 0xCF, (byte) 0xFA, (byte) 0xED, (byte) 0xFE, 0, 0, 0, 0}))))
                .contains("Mach-O");
        assertThat(rejection(siteWith("<h1>x</h1>", text("notes.txt", "#!/bin/sh\necho hi"))))
                .contains("shebang");
    }

    @Test
    void enforcesDeclaredAndActualExtractedSizeLimits() throws IOException {
        ArchiveValidator tiny = new ArchiveValidator(limits(1000, 500, 10));

        // Declared sizes exceed the limit.
        byte[] declared = zip(
                text("index.html", "x"),
                text("a.txt", "a".repeat(600)),
                text("b.txt", "b".repeat(600)));
        assertThatThrownBy(() -> tiny.validate(writeZip(declared)))
                .hasMessageContaining("exceed the maximum allowed size");

        // Unknown declared size (streaming entry): the running byte counter stops inflation.
        byte[] inflated = zip(
                text("index.html", "x"),
                streaming("big.txt", "A".repeat(100_000).getBytes(StandardCharsets.UTF_8)));
        assertThatThrownBy(() -> tiny.validate(writeZip(inflated)))
                .hasMessageContaining("exceed the maximum allowed size");

        // A single entry declaring more than the limit is rejected before inflation.
        byte[] huge = zip(text("index.html", "x"), text("huge.txt", "A".repeat(5000)));
        assertThatThrownBy(() -> tiny.validate(writeZip(huge)))
                .hasMessageContaining("exceed the maximum allowed size");
    }

    @Test
    void enforcesFileCountLimit() throws IOException {
        ArchiveValidator fewFiles = new ArchiveValidator(limits(50L * 1024 * 1024, 2, 10));
        assertThatThrownBy(() -> fewFiles.validate(writeZip(zip(
                text("index.html", "x"), text("a.html", "x"), text("b.html", "x")))))
                .hasMessageContaining("too many files (maximum 2)");

        ValidatedArchive ok = fewFiles.validate(writeZip(zip(text("index.html", "x"), text("a.html", "x"))));
        assertThat(ok.files()).hasSize(2);
    }

    @Test
    void rejectsDuplicateAndConflictingPaths() throws IOException {
        assertThat(rejection(zip(text("index.html", "x"), text("index.html", "y"))))
                .contains("duplicate file paths");
        assertThat(rejection(zip(text("index.html", "x"), text("style.css", "a"), text("STYLE.CSS", "b"))))
                .contains("duplicate file paths");
        assertThat(rejection(zip(text("index.html", "x"), text("a.html", "x"), text("a.html/b.css", "y"))))
                .contains("conflicting paths");
    }

    @Test
    void requiresRootIndexHtml() throws IOException {
        assertThat(rejection(zip(text("about.html", "x"))))
                .contains("Missing index.html at the archive root");
        assertThat(rejection(zip(text("site/index.html", "x"), text("site/about.html", "y"))))
                .contains("Missing index.html at the archive root");
    }

    @Test
    void rejectsEmptyJunkOnlyAndCorruptArchives() throws IOException {
        assertThat(rejection(zip())).contains("does not contain any website files");
        assertThat(rejection(zip(dir("css"), text("__MACOSX/._index.html", "junk"), text(".DS_Store", "junk"))))
                .contains("does not contain any website files");
        assertThat(rejection("this is definitely not a zip archive".getBytes(StandardCharsets.UTF_8)))
                .contains("not a valid ZIP archive");
        byte[] valid = ZipTestSupport.simpleSite();
        assertThat(rejection(Arrays.copyOf(valid, 20))).contains("not a valid ZIP archive");
    }
}
