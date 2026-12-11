package com.restorexpro.sync;

public enum SyncMode {
    ONE_WAY("One-Way (Source -> Target)"),
    TWO_WAY("Two-Way Bidirectional"),
    MIRROR("Mirror (Exact Copy, Deletes Extras in Target)"),
    PREVIEW_ONLY("Preview Only (Dry Run)");

    private final String displayName;

    SyncMode(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
