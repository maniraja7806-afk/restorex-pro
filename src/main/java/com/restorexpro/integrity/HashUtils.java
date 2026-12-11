package com.restorexpro.integrity;

import com.restorexpro.utils.WindowsPathUtils;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Streaming SHA-256 hashing utilities for files, streams, and manifests.
 */
public final class HashUtils {

    private static final int BUFFER_SIZE = 64 * 1024;

    private HashUtils() {
    }

    public static String sha256(Path file) throws IOException {
        Path safe = WindowsPathUtils.toLongAwarePath(file);
        try (InputStream is = Files.newInputStream(safe)) {
            return sha256(is);
        }
    }

    public static String sha256(InputStream is) throws IOException {
        MessageDigest digest = newSha256();
        byte[] buffer = new byte[BUFFER_SIZE];
        int read;
        while ((read = is.read(buffer)) != -1) {
            digest.update(buffer, 0, read);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    public static String sha256String(String text) {
        MessageDigest digest = newSha256();
        byte[] hash = digest.digest(text.getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(hash);
    }

    public static MessageDigest newSha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
        }
    }
}
