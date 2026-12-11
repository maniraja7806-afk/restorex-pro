package com.restorexpro.backup;

public enum BackupType {
    FULL("Full Backup"),
    INCREMENTAL("Incremental Backup"),
    DIFFERENTIAL("Differential Backup");

    private final String displayName;

    BackupType(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
