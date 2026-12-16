package com.zeno.support;

import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

/**
 * Builds ZIP archives in memory for tests, including deliberately malicious
 * ones (wrong modes, unusual names, streaming entries without sizes).
 */
public final class ZipTestSupport {

    private ZipTestSupport() {
    }

    public record Entry(String name, byte[] content, int unixMode, boolean streaming) {
    }

    public static Entry text(String name, String content) {
        return new Entry(name, content.getBytes(StandardCharsets.UTF_8), 0100644, false);
    }

    public static Entry bytes(String name, byte[] content) {
        return new Entry(name, content, 0100644, false);
    }

    /**
     * Entry written without a known size (data descriptor), so readers see
     * {@code getSize() == -1}; used to exercise running-byte-count protections.
     */
    public static Entry streaming(String name, byte[] content) {
        return new Entry(name, content, 0100644, true);
    }

    public static Entry mode(String name, byte[] content, int unixMode) {
        return new Entry(name, content, unixMode, false);
    }

    public static Entry dir(String name) {
        return new Entry(name.endsWith("/") ? name : name + "/", new byte[0], 040755, false);
    }

    public static byte[] zip(Entry... entries) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream();
             ZipArchiveOutputStream zip = new ZipArchiveOutputStream(out)) {
            for (Entry entry : entries) {
                ZipArchiveEntry archiveEntry = new ZipArchiveEntry(entry.name());
                archiveEntry.setUnixMode(entry.unixMode());
                if (!entry.streaming() && !entry.name().endsWith("/")) {
                    archiveEntry.setSize(entry.content().length);
                }
                zip.putArchiveEntry(archiveEntry);
                if (entry.content().length > 0) {
                    zip.write(entry.content());
                }
                zip.closeArchiveEntry();
            }
            zip.finish();
            return out.toByteArray();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    public static byte[] simpleSite() {
        return zip(
                dir("css"),
                text("index.html", "<!DOCTYPE html><html><head><link rel=\"stylesheet\" href=\"css/style.css\"></head>"
                        + "<body><h1>Hello Zeno</h1><script src=\"js/app.js\"></script></body></html>"),
                text("css/style.css", "body { color: #0f172a; }"),
                dir("js"),
                text("js/app.js", "console.log('zeno');"),
                dir("assets"),
                bytes("assets/logo.png", new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3, 4}));
    }

    /**
     * Replaces ASCII occurrences of {@code from} with {@code to} (same byte
     * length) directly in the produced ZIP bytes. Commons Compress rewrites
     * backslashes to slashes when writing, so this is how tests craft archives
     * with raw backslash entry names as a malicious client could send them.
     */
    public static byte[] replaceAscii(byte[] data, String from, String to) {
        byte[] source = from.getBytes(StandardCharsets.US_ASCII);
        byte[] target = to.getBytes(StandardCharsets.US_ASCII);
        if (source.length != target.length) {
            throw new IllegalArgumentException("Replacement must have the same length");
        }
        byte[] out = data.clone();
        outer:
        for (int i = 0; i <= out.length - source.length; i++) {
            for (int j = 0; j < source.length; j++) {
                if (out[i + j] != source[j]) {
                    continue outer;
                }
            }
            System.arraycopy(target, 0, out, i, target.length);
        }
        return out;
    }

    public static byte[] siteWith(String indexHtml, Entry... extra) {
        Entry[] entries = new Entry[extra.length + 1];
        entries[0] = text("index.html", indexHtml);
        System.arraycopy(extra, 0, entries, 1, extra.length);
        return zip(entries);
    }
}
