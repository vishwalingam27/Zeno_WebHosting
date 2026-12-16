package com.zeno.storage;

/**
 * Result of extracting a validated archive into a fresh staging directory.
 *
 * @param fileCount  number of extracted content files
 * @param totalSize  total extracted bytes
 * @param entryFile  relative path of the root index document
 */
public record ExtractionResult(int fileCount, long totalSize, String entryFile) {
}
