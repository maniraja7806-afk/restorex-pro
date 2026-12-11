package com.restorexpro.utils;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;

/**
 * Windows path normalization, UNC share detection, long-path handling, and path-traversal guards.
 */
public final class WindowsPathUtils {

    private static final boolean IS_WINDOWS =
            System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");

    private WindowsPathUtils() {
    }

    public static boolean isWindows() {
        return IS_WINDOWS;
    }

    /**
     * Converts a long Windows path (>= 240 chars) into extended-length \\?\ or \\?\UNC\ form when applicable.
     */
    public static Path toLongAwarePath(Path path) {
        if (!IS_WINDOWS || path == null) {
            return path;
        }
        Path abs = path.toAbsolutePath().normalize();
        String raw = abs.toString();
        if (raw.startsWith("\\\\?\\") || raw.length() < 240) {
            return abs;
        }
        try {
            if (raw.startsWith("\\\\")) {
                return Paths.get("\\\\?\\UNC\\" + raw.substring(2));
            }
            return Paths.get("\\\\?\\" + raw);
        } catch (InvalidPathException ignored) {
            return abs;
        }
    }

    public static boolean isNetworkShare(Path path) {
        if (path == null) {
            return false;
        }
        String raw = path.toString();
        return raw.startsWith("\\\\") && !raw.startsWith("\\\\?\\");
    }

    /**
     * Resolves a relative entry safely inside targetRoot, preventing zip-slip / directory traversal.
     */
    public static Path resolveSafely(Path targetRoot, String relativeEntry) {
        String cleaned = relativeEntry.replace('\\', '/');
        while (cleaned.startsWith("/")) {
            cleaned = cleaned.substring(1);
        }
        Path rootNorm = targetRoot.toAbsolutePath().normalize();
        Path resolved = rootNorm.resolve(cleaned).normalize();
        if (!resolved.startsWith(rootNorm)) {
            throw new SecurityException("Blocked unsafe path traversal attempt: " + relativeEntry);
        }
        return resolved;
    }

    public static String toUnixRelative(Path baseDir, Path file) {
        return baseDir.toAbsolutePath().normalize()
                .relativize(file.toAbsolutePath().normalize())
                .toString()
                .replace('\\', '/');
    }

    /**
     * Sanitizes a string for safe inclusion in a folder or filename on Windows.
     */
    public static String sanitizeFileName(String name) {
        if (name == null || name.isBlank()) {
            return "unnamed";
        }
        return name.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
    }
}
