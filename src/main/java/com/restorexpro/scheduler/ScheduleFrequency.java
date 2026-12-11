package com.restorexpro.scheduler;

public enum ScheduleFrequency {
    ONE_TIME("One-Time"),
    DAILY("Daily"),
    WEEKLY("Weekly"),
    MONTHLY("Monthly"),
    CUSTOM("Custom Interval");

    private final String displayName;

    ScheduleFrequency(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
