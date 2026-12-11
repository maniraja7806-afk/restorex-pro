package com.restorexpro.sync;

public enum ConflictStrategy {
    SKIP_CONFLICTS("Keep Both Untouched (Safe)"),
    PREFER_SOURCE("Keep Source Version"),
    PREFER_TARGET("Keep Target Version"),
    KEEP_NEWER("Keep Newer Timestamp"),
    KEEP_BOTH_RENAME("Keep Both (Rename Conflict Copy)");

    private final String displayName;

    ConflictStrategy(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
