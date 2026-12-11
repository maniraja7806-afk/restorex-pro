package com.restorexpro.utils;

import java.nio.file.FileSystems;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Matches relative file paths against comma/semicolon/newline-separated glob include and exclude patterns.
 */
public final class PatternMatcher {

    private final List<PathMatcher> includeMatchers;
    private final List<PathMatcher> excludeMatchers;

    public PatternMatcher(List<String> includePatterns, List<String> excludePatterns) {
        this.includeMatchers = compileMatchers(includePatterns);
        this.excludeMatchers = compileMatchers(excludePatterns);
    }

    public static List<String> parsePatterns(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        return Arrays.stream(raw.split("[,;\\r\\n]+"))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    private static List<PathMatcher> compileMatchers(List<String> patterns) {
        List<PathMatcher> matchers = new ArrayList<>();
        if (patterns == null) {
            return matchers;
        }
        for (String pattern : patterns) {
            String normalized = pattern.trim().replace('\\', '/');
            if (normalized.isEmpty()) {
                continue;
            }
            matchers.add(FileSystems.getDefault().getPathMatcher("glob:" + normalized));
            // Also match anywhere in tree if user entered a simple filename pattern like "*.tmp"
            if (!normalized.contains("/") && !normalized.startsWith("**")) {
                matchers.add(FileSystems.getDefault().getPathMatcher("glob:**/" + normalized));
            }
        }
        return matchers;
    }

    /**
     * Returns true if the relative path matches include rules (or includes are empty)
     * and does not match any exclude rule.
     */
    public boolean matches(Path relativePath) {
        if (relativePath == null) {
            return false;
        }
        Path fileName = relativePath.getFileName();
        for (PathMatcher exclude : excludeMatchers) {
            if (exclude.matches(relativePath) || (fileName != null && exclude.matches(fileName))) {
                return false;
            }
        }
        if (includeMatchers.isEmpty()) {
            return true;
        }
        for (PathMatcher include : includeMatchers) {
            if (include.matches(relativePath) || (fileName != null && include.matches(fileName))) {
                return true;
            }
        }
        return false;
    }
}
