package com.restorexpro.retention;

/**
 * Configures how long backup sessions and file versions are retained.
 */
public class RetentionPolicy {
    private int keepLatestN = 5;
    private int keepDailyForDays = 7;
    private int keepWeeklyForDays = 28;
    private int keepMonthlyForDays = 180;
    private boolean protectLatestVerified = true;

    public RetentionPolicy() {
    }

    public RetentionPolicy(int keepLatestN, int keepDailyForDays, int keepWeeklyForDays, int keepMonthlyForDays, boolean protectLatestVerified) {
        this.keepLatestN = keepLatestN;
        this.keepDailyForDays = keepDailyForDays;
        this.keepWeeklyForDays = keepWeeklyForDays;
        this.keepMonthlyForDays = keepMonthlyForDays;
        this.protectLatestVerified = protectLatestVerified;
    }

    public int getKeepLatestN() {
        return keepLatestN;
    }

    public void setKeepLatestN(int keepLatestN) {
        this.keepLatestN = Math.max(1, keepLatestN);
    }

    public int getKeepDailyForDays() {
        return keepDailyForDays;
    }

    public void setKeepDailyForDays(int keepDailyForDays) {
        this.keepDailyForDays = Math.max(0, keepDailyForDays);
    }

    public int getKeepWeeklyForDays() {
        return keepWeeklyForDays;
    }

    public void setKeepWeeklyForDays(int keepWeeklyForDays) {
        this.keepWeeklyForDays = Math.max(0, keepWeeklyForDays);
    }

    public int getKeepMonthlyForDays() {
        return keepMonthlyForDays;
    }

    public void setKeepMonthlyForDays(int keepMonthlyForDays) {
        this.keepMonthlyForDays = Math.max(0, keepMonthlyForDays);
    }

    public boolean isProtectLatestVerified() {
        return protectLatestVerified;
    }

    public void setProtectLatestVerified(boolean protectLatestVerified) {
        this.protectLatestVerified = protectLatestVerified;
    }
}
