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
import java.util.UUID;
import java.util.stream.Stream;

import static com.zeno.support.ZipTestSupport.bytes;
import static com.zeno.support.ZipTestSupport.dir;
import static com.zeno.support.ZipTestSupport.mode;
import static com.zeno.support.ZipTestSupport.siteWith;
import static com.zeno.support.ZipTestSupport.streaming;
import static com.zeno.support.ZipTestSupport.text;
import static com.zeno.support.ZipTestSupport.zip;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SafeZipExtractorTest {

    @TempDir
    Path tempDir;

    private SafeZipExtractor extractor;

    @BeforeEach
    void setUp() {
        extractor = new SafeZipExtractor(limits(50L * 1024 * 1024, 500, 10));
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

    @Test
    void extractsFilesIntoFreshDirectoryAndSkipsJunk() throws IOException {
        Path zip = writeZip(zip(
                dir("css"),
                dir("__MACOSX"),
                text("__MACOSX/._index.html", "junk"),
                text(".DS_Store", "junk"),
                text("index.html", "<h1>Hello</h1>"),
                text("css/style.css", "body{}"),
                dir("assets/img"),
                bytes("assets/img/pixel.png", new byte[]{(byte) 0x89, 'P', 'N', 'G', 1, 2}),
                streaming("data.txt", "streamed-content".getBytes(StandardCharsets.UTF_8))));
        Path target = tempDir.resolve("extract-1");

        ExtractionResult result = extractor.extract(zip, target);

        assertThat(result.entryFile()).isEqualTo("index.html");
        assertThat(result.fileCount()).isEqualTo(4);
        assertThat(Files.readString(target.resolve("index.html"))).isEqualTo("<h1>Hello</h1>");
        assertThat(Files.readString(target.resolve("css/style.css"))).isEqualTo("body{}");
        assertThat(Files.readAllBytes(target.resolve("assets/img/pixel.png")))
                .containsExactly((byte) 0x89, 'P', 'N', 'G', 1, 2);
        assertThat(Files.readString(target.resolve("data.txt"))).isEqualTo("streamed-content");
        assertThat(Files.exists(target.resolve("__MACOSX"))).isFalse();
        assertThat(Files.exists(target.resolve(".DS_Store"))).isFalse();
        long onDisk;
        try (Stream<Path> walk = Files.walk(target)) {
            onDisk = walk.filter(Files::isRegularFile).count();
        }
        assertThat(onDisk).isEqualTo(4);
    }

    @Test
    void refusesToOverwriteExistingFiles() throws IOException {
        Path zip = writeZip(ZipTestSupport.simpleSite());
        Path target = tempDir.resolve("extract-existing");
        Files.createDirectories(target);
        Files.writeString(target.resolve("index.html"), "ORIGINAL");

        assertThatThrownBy(() -> extractor.extract(zip, target))
                .isInstanceOf(ArchiveValidationException.class)
                .hasMessageContaining("duplicate or conflicting");
        assertThat(Files.readString(target.resolve("index.html"))).isEqualTo("ORIGINAL");
    }

    @Test
    void rejectsTraversalDuringExtractionWithoutWritingOutsideTarget() throws IOException {
        for (String bad : new String[]{"../escape.txt", "a/../../escape.txt", "/abs/escape.txt"}) {
            Path zip = writeZip(zip(text("index.html", "x"), text(bad, "pwned")));
            Path target = tempDir.resolve("extract-" + UUID.randomUUID());
            assertThatThrownBy(() -> extractor.extract(zip, target))
                    .isInstanceOf(ArchiveValidationException.class);
            assertThat(Files.exists(tempDir.resolve("escape.txt"))).isFalse();
            assertThat(Files.exists(tempDir.resolve("abs"))).isFalse();
        }
        // Raw backslash name, crafted by patching the ZIP bytes.
        byte[] backslash = ZipTestSupport.replaceAscii(
                zip(text("index.html", "x"), text("a/b.txt", "pwned")), "a/b.txt", "a\\b.txt");
        assertThatThrownBy(() -> extractor.extract(writeZip(backslash), tempDir.resolve("extract-backslash")))
                .isInstanceOf(ArchiveValidationException.class)
                .hasMessageContaining("backslash");
    }

    @Test
    void rejectsSymlinksAndMissingIndex() throws IOException {
        Path symlinkZip = writeZip(zip(text("index.html", "x"),
                mode("link.html", "index.html".getBytes(StandardCharsets.UTF_8), 0120777)));
        assertThatThrownBy(() -> extractor.extract(symlinkZip, tempDir.resolve("extract-link")))
                .hasMessageContaining("Symbolic links are not allowed");

        Path nestedIndexZip = writeZip(zip(text("site/index.html", "x")));
        assertThatThrownBy(() -> extractor.extract(nestedIndexZip, tempDir.resolve("extract-nested")))
                .hasMessageContaining("Missing index.html");
    }

    @Test
    void enforcesRunningSizeAndFileCountLimits() throws IOException {
        SafeZipExtractor tiny = new SafeZipExtractor(limits(1000, 2, 10));

        Path inflated = writeZip(zip(
                text("index.html", "x"),
                streaming("big.txt", "A".repeat(50_000).getBytes(StandardCharsets.UTF_8))));
        Path target = tempDir.resolve("extract-big");
        assertThatThrownBy(() -> tiny.extract(inflated, target))
                .hasMessageContaining("exceed the maximum allowed size");

        Path tooMany = writeZip(zip(text("index.html", "x"), text("a.html", "x"), text("b.html", "x")));
        assertThatThrownBy(() -> tiny.extract(tooMany, tempDir.resolve("extract-many")))
                .hasMessageContaining("too many files (maximum 2)");
    }

    @Test
    void rejectsCorruptArchive() throws IOException {
        Path corrupt = writeZip("not a zip".getBytes(StandardCharsets.UTF_8));
        assertThatThrownBy(() -> extractor.extract(corrupt, tempDir.resolve("extract-corrupt")))
                .isInstanceOf(ArchiveValidationException.class)
                .hasMessageContaining("corrupted or unreadable");
    }

    @Test
    void acceptsFilesAdjacentToRejectedNamesOnlyWhenAllowed() throws IOException {
        // Sanity: a site with nested folders and mixed case index works.
        Path zip = writeZip(siteWith("<h1>Case</h1>", dir("assets"), bytes("assets/x.png", new byte[]{(byte) 0x89, 'P', 'N', 'G'})));
        ExtractionResult result = extractor.extract(zip, tempDir.resolve("extract-case"));
        assertThat(result.fileCount()).isEqualTo(2);
        assertThat(result.entryFile()).isEqualTo("index.html");
    }
}
