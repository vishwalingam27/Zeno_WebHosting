package com.zeno.storage;

import com.zeno.config.StorageProperties;
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipFile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * First pipeline pass: inspects every entry of an uploaded ZIP without
 * extracting anything to disk.
 *
 * <p>The archive is opened through {@link ZipFile}, which reads the central
 * directory. That is important for security: the central directory carries the
 * real entry sizes and Unix modes (symlink / special-file bits), whereas the
 * local headers read by a streaming parser can disagree with it.</p>
 *
 * <p>Checks, in order: entry count, path safety (no absolute paths, drive
 * letters, backslashes, {@code ..}, control characters, reserved device
 * names), depth limit, symlinks and special files, extension allow/block
 * lists, declared and <em>actual</em> uncompressed size (ZIP bomb protection
 * is based on bytes really inflated, not only on headers), executable magic
 * bytes, duplicate/conflicting paths and the presence of a root
 * {@code index.html}.</p>
 */
@Component
public class ArchiveValidator {

    private static final Logger log = LoggerFactory.getLogger(ArchiveValidator.class);
    private static final int BUFFER_SIZE = 16 * 1024;
    private static final int EXTRA_ENTRY_ALLOWANCE = 300;

    private final StorageProperties properties;

    public ArchiveValidator(StorageProperties properties) {
        this.properties = properties;
    }

    public ValidatedArchive validate(Path zipFile) {
        long maxBytes = properties.maxExtractedSize().toBytes();
        int maxFiles = properties.maxFileCount();
        int maxDepth = properties.maxArchiveDepth();

        try (ZipFile zip = openZip(zipFile)) {
            List<String> files = new ArrayList<>();
            Set<String> filePathsLower = new HashSet<>();
            long totalBytes = 0;
            long declaredTotal = 0;
            long entriesSeen = 0;
            String entryFile = null;
            byte[] buffer = new byte[BUFFER_SIZE];

            Enumeration<ZipArchiveEntry> entries = zip.getEntries();
            while (entries.hasMoreElements()) {
                ZipArchiveEntry entry = entries.nextElement();
                entriesSeen++;
                if (entriesSeen > maxFiles + EXTRA_ENTRY_ALLOWANCE) {
                    throw new ArchiveValidationException(
                            "The archive contains too many entries (maximum " + maxFiles + " files).");
                }

                String name = entry.getName();
                String nameError = ArchiveRules.validateEntryName(name, maxDepth);
                if (nameError != null) {
                    throw new ArchiveValidationException("Invalid file path in the archive (\""
                            + ArchiveRules.displayName(name) + "\"): " + nameError + ".");
                }

                if (entry.isUnixSymlink()) {
                    throw new ArchiveValidationException("Symbolic links are not allowed in the archive.");
                }
                int unixType = entry.getUnixMode() & 0170000;
                if (unixType != 0 && unixType != 0100000 && unixType != 0040000) {
                    throw new ArchiveValidationException("Special files are not allowed in the archive.");
                }

                if (entry.isDirectory() || ArchiveRules.isJunkFile(name)) {
                    continue;
                }

                if (files.size() >= maxFiles) {
                    throw new ArchiveValidationException(
                            "The archive contains too many files (maximum " + maxFiles + ").");
                }

                String extensionError = ArchiveRules.validateExtension(name);
                if (extensionError != null) {
                    throw new ArchiveValidationException("Rejected file \""
                            + ArchiveRules.displayName(name) + "\": " + extensionError + ".");
                }

                long declared = entry.getSize();
                if (declared > maxBytes) {
                    throw tooLarge(maxBytes);
                }
                if (declared > 0) {
                    declaredTotal += declared;
                    if (declaredTotal > maxBytes) {
                        throw tooLarge(maxBytes);
                    }
                }
                if (!zip.canReadEntryData(entry)) {
                    throw new ArchiveValidationException("Rejected file \""
                            + ArchiveRules.displayName(name)
                            + "\": it is encrypted or uses an unsupported compression method.");
                }

                byte[] head = new byte[4];
                int headLength = 0;
                long entryBytes = 0;
                try (InputStream in = zip.getInputStream(entry)) {
                    int read;
                    while ((read = in.read(buffer)) != -1) {
                        if (headLength < 4) {
                            int copy = Math.min(4 - headLength, read);
                            System.arraycopy(buffer, 0, head, headLength, copy);
                            headLength += copy;
                        }
                        entryBytes += read;
                        totalBytes += read;
                        if (entryBytes > maxBytes || totalBytes > maxBytes) {
                            throw tooLarge(maxBytes);
                        }
                    }
                }

                String magicError = ArchiveRules.validateMagic(head, headLength);
                if (magicError != null) {
                    throw new ArchiveValidationException("Rejected file \""
                            + ArchiveRules.displayName(name) + "\": " + magicError + ".");
                }

                String lower = name.toLowerCase(Locale.ROOT);
                if (!filePathsLower.add(lower)) {
                    throw new ArchiveValidationException("The archive contains duplicate file paths (\""
                            + ArchiveRules.displayName(name) + "\").");
                }
                files.add(name);
                if (lower.equals("index.html")) {
                    entryFile = name;
                }
            }

            if (files.isEmpty()) {
                throw new ArchiveValidationException("The archive does not contain any website files.");
            }

            // A file path must not also be a directory prefix of another file.
            for (String path : filePathsLower) {
                int slash = path.lastIndexOf('/');
                while (slash > 0) {
                    String parent = path.substring(0, slash);
                    if (filePathsLower.contains(parent)) {
                        throw new ArchiveValidationException("The archive contains conflicting paths (\""
                                + ArchiveRules.displayName(parent) + "\").");
                    }
                    slash = parent.lastIndexOf('/');
                }
            }

            if (entryFile == null) {
                throw new ArchiveValidationException(
                        "Missing index.html at the archive root. Place index.html at the top level of the ZIP.");
            }

            return new ValidatedArchive(List.copyOf(files), totalBytes, entryFile);
        } catch (ArchiveValidationException ex) {
            throw ex;
        } catch (IOException | IllegalArgumentException ex) {
            log.debug("Rejected invalid archive: {}", ex.toString());
            throw new ArchiveValidationException("The file is not a valid ZIP archive or it is corrupted.");
        }
    }

    static ZipFile openZip(Path zipFile) throws IOException {
        return ZipFile.builder()
                .setPath(zipFile)
                .setCharset(StandardCharsets.UTF_8)
                .setUseUnicodeExtraFields(true)
                .get();
    }

    private static ArchiveValidationException tooLarge(long maxBytes) {
        return new ArchiveValidationException("The extracted contents exceed the maximum allowed size of "
                + formatMegabytes(maxBytes) + ".");
    }

    static String formatMegabytes(long bytes) {
        if (bytes % (1024L * 1024L) == 0) {
            return (bytes / (1024L * 1024L)) + " MB";
        }
        return bytes + " bytes";
    }
}
