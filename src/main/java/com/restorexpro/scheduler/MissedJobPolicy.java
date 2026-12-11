package com.restorexpro.scheduler;

public enum MissedJobPolicy {
    RUN_IMMEDIATELY("Run Immediately on Next Launch"),
    SKIP_TO_NEXT("Skip to Next Scheduled Time");

    private final String displayName;

    MissedJobPolicy(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
