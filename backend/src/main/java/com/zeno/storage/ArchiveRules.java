package com.zeno.storage;

import java.util.Locale;
import java.util.Set;

/**
 * Pure rules applied to every ZIP entry during validation and extraction.
 * Keeping them in one place guarantees that both passes agree on what is
 * allowed.
 */
public final class ArchiveRules {

    /**
     * Extensions that may be part of a static website. Anything not listed is
     * rejected (allow-list instead of a block-list).
     */
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of(
            // markup, styles, scripts, data
            "html", "htm", "css", "js", "mjs", "json", "webmanifest", "map",
            "txt", "md", "xml", "csv", "yaml", "yml", "pdf", "ico",
            // images
            "png", "jpg", "jpeg", "gif", "webp", "avif", "svg", "bmp", "tif", "tiff",
            // fonts
            "woff", "woff2", "ttf", "otf", "eot",
            // audio / video / captions
            "mp4", "webm", "ogg", "ogv", "mp3", "wav", "flac", "aac", "m4a", "vtt",
            // misc
            "wasm");

    /**
     * Nested archive formats. Rejected outright, which is stricter than any
     * depth limit and removes the "archive in archive" attack surface.
     */
    private static final Set<String> ARCHIVE_EXTENSIONS = Set.of(
            "zip", "tar", "gz", "tgz", "bz2", "tbz2", "xz", "txz", "7z", "rar",
            "jar", "war", "ear", "iso", "cab", "zst", "lz4", "apk", "deb", "rpm", "dmg");

    /**
     * Executable / server-side script formats. Rejected with their own clear
     * message even if they would also fail the allow-list.
     */
    private static final Set<String> EXECUTABLE_EXTENSIONS = Set.of(
            "exe", "dll", "so", "dylib", "bat", "cmd", "com", "msi", "msp", "scr",
            "pif", "cpl", "sys", "lnk", "reg", "inf", "ps1", "psm1", "psd1", "vbs",
            "vbe", "wsf", "wsh", "hta", "sh", "bash", "zsh", "fish", "php", "phtml",
            "jsp", "jspx", "asp", "aspx", "cgi", "pl", "py", "pyc", "rb", "class",
            "app", "msix", "appx", "jar", "war", "ear");

    private static final Set<String> RESERVED_WINDOWS_NAMES = Set.of(
            "CON", "PRN", "AUX", "NUL",
            "COM1", "COM2", "COM3", "COM4", "COM5", "COM6", "COM7", "COM8", "COM9",
            "LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8", "LPT9");

    private static final int MAX_PATH_LENGTH = 300;
    private static final int MAX_SEGMENT_LENGTH = 200;
    private static final String FORBIDDEN_NAME_CHARS = "*?\"<>|";

    private ArchiveRules() {
    }

    /**
     * Returns the lowercase extension, or {@code null} when the file name has
     * no extension.
     */
    public static String extensionOf(String name) {
        int slash = name.lastIndexOf('/');
        String base = slash >= 0 ? name.substring(slash + 1) : name;
        int dot = base.lastIndexOf('.');
        if (dot <= 0 || dot == base.length() - 1) {
            return null;
        }
        return base.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    /**
     * Validates the archive-relative path of an entry.
     *
     * @return a short reason when the name is unsafe, or {@code null} when accepted
     */
    public static String validateEntryName(String name, int maxDepth) {
        if (name == null || name.isEmpty()) {
            return "empty file name";
        }
        if (name.startsWith("/") || name.startsWith("\\")) {
            return "absolute paths are not allowed";
        }
        if (name.length() > MAX_PATH_LENGTH) {
            return "path is too long";
        }
        if (name.indexOf('\\') >= 0) {
            return "backslash characters are not allowed";
        }
        if (name.indexOf(':') >= 0) {
            return "colon characters are not allowed";
        }
        boolean directory = name.endsWith("/");
        String trimmed = directory ? name.substring(0, name.length() - 1) : name;
        if (trimmed.isEmpty()) {
            return "invalid path";
        }
        String[] segments = trimmed.split("/", -1);
        if (segments.length > maxDepth) {
            return "directory nesting exceeds the maximum depth of " + maxDepth;
        }
        for (String segment : segments) {
            if (segment.isEmpty() || segment.equals(".") || segment.equals("..")) {
                return "path traversal segments are not allowed";
            }
            if (segment.length() > MAX_SEGMENT_LENGTH) {
                return "file name is too long";
            }
            for (int i = 0; i < segment.length(); i++) {
                char c = segment.charAt(i);
                if (c < 0x20 || c == 0x7F) {
                    return "control characters are not allowed in file names";
                }
                if (FORBIDDEN_NAME_CHARS.indexOf(c) >= 0) {
                    return "special characters are not allowed in file names";
                }
            }
            if (segment.endsWith(".") || segment.endsWith(" ")) {
                return "file names must not end with a dot or a space";
            }
            int dot = segment.indexOf('.');
            String base = dot >= 0 ? segment.substring(0, dot) : segment;
            if (RESERVED_WINDOWS_NAMES.contains(base.toUpperCase(Locale.ROOT))) {
                return "reserved device names are not allowed";
            }
        }
        return null;
    }

    /**
     * Applies {@link #validateEntryName(String, int)} and returns the clean
     * relative path (trailing slash removed). Throws when the name is unsafe.
     */
    public static String requireSafeRelativePath(String name, int maxDepth) {
        String error = validateEntryName(name, maxDepth);
        if (error != null) {
            throw new ArchiveValidationException("Invalid file path in the archive: " + error + ".");
        }
        return name.endsWith("/") ? name.substring(0, name.length() - 1) : name;
    }

    /**
     * Validates the extension of a regular file against the allow-list, the
     * nested-archive block and the executable block.
     *
     * @return a user-facing reason when rejected, or {@code null} when accepted
     */
    public static String validateExtension(String name) {
        String ext = extensionOf(name);
        if (ext == null) {
            return "files without an extension are not supported";
        }
        if (ARCHIVE_EXTENSIONS.contains(ext)) {
            return "nested archives are not allowed (." + ext + ")";
        }
        if (EXECUTABLE_EXTENSIONS.contains(ext)) {
            return "executable files are not allowed (." + ext + ")";
        }
        if (!ALLOWED_EXTENSIONS.contains(ext)) {
            return "unsupported file type (." + ext + ")";
        }
        return null;
    }

    public static boolean isAllowedExtension(String extension) {
        return extension != null && ALLOWED_EXTENSIONS.contains(extension);
    }

    /**
     * Operating-system metadata that archivers add automatically and that is
     * safe to ignore (it is neither extracted nor counted as website content).
     */
    public static boolean isJunkFile(String name) {
        if (name.startsWith("__MACOSX/")) {
            return true;
        }
        int slash = name.lastIndexOf('/');
        String base = slash >= 0 ? name.substring(slash + 1) : name;
        return base.equals(".DS_Store")
                || base.equalsIgnoreCase("Thumbs.db")
                || base.equalsIgnoreCase("desktop.ini");
    }

    /**
     * Rejects content whose leading bytes identify an executable or script,
     * regardless of the file extension.
     *
     * @return a short reason when executable content is detected, else {@code null}
     */
    public static String validateMagic(byte[] head, int length) {
        if (length >= 2 && head[0] == 'M' && head[1] == 'Z') {
            return "executable content was detected (Windows PE)";
        }
        if (length >= 4 && head[0] == 0x7F && head[1] == 'E' && head[2] == 'L' && head[3] == 'F') {
            return "executable content was detected (ELF)";
        }
        if (length >= 4 && matches(head, 0xCA, 0xFE, 0xBA, 0xBE)) {
            return "executable content was detected (Mach-O or Java class)";
        }
        if (length >= 4 && (matches(head, 0xFE, 0xED, 0xFA, 0xCE)
                || matches(head, 0xFE, 0xED, 0xFA, 0xCF)
                || matches(head, 0xCE, 0xFA, 0xED, 0xFE)
                || matches(head, 0xCF, 0xFA, 0xED, 0xFE))) {
            return "executable content was detected (Mach-O)";
        }
        if (length >= 2 && head[0] == '#' && head[1] == '!') {
            return "script content is not allowed (shebang)";
        }
        return null;
    }

    private static boolean matches(byte[] head, int b0, int b1, int b2, int b3) {
        return (head[0] & 0xFF) == b0 && (head[1] & 0xFF) == b1
                && (head[2] & 0xFF) == b2 && (head[3] & 0xFF) == b3;
    }

    /**
     * Makes an archive-provided name safe for inclusion in an error message:
     * strips control characters and truncates.
     */
    public static String displayName(String name) {
        if (name == null) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < name.length() && builder.length() < 80; i++) {
            char c = name.charAt(i);
            builder.append(c < 0x20 || c == 0x7F ? '?' : c);
        }
        return builder.toString();
    }
}
