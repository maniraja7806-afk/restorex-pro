package com.restorexpro.restore;

public enum ConflictResolution {
    ASK("Prompt on Conflict"),
    OVERWRITE("Overwrite Existing"),
    SKIP("Skip Existing"),
    RENAME("Keep Both (Rename)");

    private final String displayName;

    ConflictResolution(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
