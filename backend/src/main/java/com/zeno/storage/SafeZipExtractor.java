package com.zeno.storage;

import com.zeno.config.StorageProperties;
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipFile;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Enumeration;

/**
 * Second pipeline pass: streams the accepted entries of a validated ZIP into a
 * brand-new staging directory.
 *
 * <p>The archive itself is untrusted, so every rule is enforced again while
 * extracting, using the central-directory view of the archive ({@link ZipFile}):
 * path confinement ({@link Path#startsWith(Path)}), no overwrite
 * ({@code CREATE_NEW}), running limits for byte count and file count, no
 * symlinks, and a post-check that the root {@code index.html} really exists as
 * a regular file.</p>
 */
@Component
public class SafeZipExtractor {

    private static final int BUFFER_SIZE = 16 * 1024;

    private final StorageProperties properties;

    public SafeZipExtractor(StorageProperties properties) {
        this.properties = properties;
    }

    /**
     * Extracts the archive into {@code targetDir}, which must be a fresh
     * directory. On any failure the caller removes the directory.
     */
    public ExtractionResult extract(Path zipFile, Path targetDir) {
        long maxBytes = properties.maxExtractedSize().toBytes();
        int maxFiles = properties.maxFileCount();
        int maxDepth = properties.maxArchiveDepth();

        try {
            Files.createDirectories(targetDir);
            Path root = targetDir.toAbsolutePath().normalize();
            int fileCount = 0;
            long totalSize = 0;
            String entryFile = null;
            byte[] buffer = new byte[BUFFER_SIZE];

            try (ZipFile zip = ArchiveValidator.openZip(zipFile)) {
                Enumeration<ZipArchiveEntry> entries = zip.getEntries();
                while (entries.hasMoreElements()) {
                    ZipArchiveEntry entry = entries.nextElement();
                    if (entry.isUnixSymlink()) {
                        throw new ArchiveValidationException("Symbolic links are not allowed in the archive.");
                    }
                    String name = entry.getName();
                    if (entry.isDirectory() || ArchiveRules.isJunkFile(name)) {
                        continue;
                    }
                    String relative = ArchiveRules.requireSafeRelativePath(name, maxDepth);
                    Path destination = root.resolve(relative).normalize();
                    if (!destination.startsWith(root) || destination.equals(root)) {
                        throw new ArchiveValidationException("Invalid file path in the archive.");
                    }
                    if (++fileCount > maxFiles) {
                        throw new ArchiveValidationException(
                                "The archive contains too many files (maximum " + maxFiles + ").");
                    }
                    if (!zip.canReadEntryData(entry)) {
                        throw new ArchiveValidationException("Rejected file \""
                                + ArchiveRules.displayName(name)
                                + "\": it is encrypted or uses an unsupported compression method.");
                    }
                    Path parent = destination.getParent();
                    if (parent != null) {
                        Files.createDirectories(parent);
                    }
                    try (InputStream in = zip.getInputStream(entry);
                         OutputStream out = Files.newOutputStream(destination,
                                 StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
                        int read;
                        while ((read = in.read(buffer)) != -1) {
                            totalSize += read;
                            if (totalSize > maxBytes) {
                                throw new ArchiveValidationException(
                                        "The extracted contents exceed the maximum allowed size of "
                                                + ArchiveValidator.formatMegabytes(maxBytes) + ".");
                            }
                            out.write(buffer, 0, read);
                        }
                    }
                    if (relative.equalsIgnoreCase("index.html") && relative.indexOf('/') < 0) {
                        entryFile = relative;
                    }
                }
            }

            if (fileCount == 0) {
                throw new ArchiveValidationException("The archive does not contain any website files.");
            }
            if (entryFile == null) {
                throw new ArchiveValidationException(
                        "Missing index.html at the archive root. Place index.html at the top level of the ZIP.");
            }

            Path index = root.resolve(entryFile).normalize();
            if (!index.startsWith(root) || !Files.isRegularFile(index, LinkOption.NOFOLLOW_LINKS)) {
                throw new ArchiveValidationException("Missing index.html at the archive root.");
            }

            return new ExtractionResult(fileCount, totalSize, entryFile);
        } catch (FileAlreadyExistsException ex) {
            throw new ArchiveValidationException(
                    "The archive contains duplicate or conflicting file paths.");
        } catch (ArchiveValidationException ex) {
            throw ex;
        } catch (IOException | IllegalArgumentException ex) {
            throw new ArchiveValidationException(
                    "The ZIP archive could not be extracted because it is corrupted or unreadable.");
        }
    }
}
