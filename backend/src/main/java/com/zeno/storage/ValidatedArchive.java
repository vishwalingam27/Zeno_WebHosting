package com.zeno.storage;

import java.util.List;

/**
 * Result of a successful validation pass over an uploaded ZIP.
 *
 * @param files      accepted file entries (junk and directories excluded)
 * @param totalSize  actual uncompressed size in bytes
 * @param entryFile  name of the root {@code index.html} entry as stored in the archive
 */
public record ValidatedArchive(List<String> files, long totalSize, String entryFile) {
}
