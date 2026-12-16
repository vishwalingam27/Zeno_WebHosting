package com.zeno.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

/**
 * Storage and upload limits bound from {@code app.storage.*}.
 *
 * @param root             directory that holds published releases (relative to the backend working directory)
 * @param stagingRoot      directory for temporary upload/extraction work (same filesystem as {@code root})
 * @param maxUploadSize    maximum accepted ZIP upload size
 * @param maxExtractedSize maximum total uncompressed size of one site
 * @param maxFileCount     maximum number of files in one archive
 * @param maxArchiveDepth  maximum directory nesting depth inside one archive
 */
@ConfigurationProperties(prefix = "app.storage")
public record StorageProperties(
        String root,
        String stagingRoot,
        DataSize maxUploadSize,
        DataSize maxExtractedSize,
        int maxFileCount,
        int maxArchiveDepth
) {

    public StorageProperties {
        if (root == null || root.isBlank()) {
            root = "./storage/sites";
        }
        if (stagingRoot == null || stagingRoot.isBlank()) {
            stagingRoot = "./storage/tmp";
        }
        if (maxUploadSize == null || maxUploadSize.toBytes() <= 0) {
            maxUploadSize = DataSize.ofMegabytes(10);
        }
        if (maxExtractedSize == null || maxExtractedSize.toBytes() <= 0) {
            maxExtractedSize = DataSize.ofMegabytes(50);
        }
        if (maxFileCount <= 0) {
            maxFileCount = 500;
        }
        if (maxArchiveDepth <= 0) {
            maxArchiveDepth = 10;
        }
    }
}
