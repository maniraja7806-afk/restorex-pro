package com.restorexpro.sync;

public enum SyncAction {
    COPY_TO_TARGET("Copy to Target"),
    UPDATE_TARGET("Update Target"),
    COPY_TO_SOURCE("Copy to Source"),
    UPDATE_SOURCE("Update Source"),
    DELETE_TARGET("Delete from Target"),
    CONFLICT("Conflict - Needs Decision"),
    UNCHANGED("Unchanged");

    private final String displayName;

    SyncAction(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
