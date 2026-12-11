package com.restorexpro.settings;

import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Persistent application preferences.
 */
public class AppSettings {

    public enum ThemeMode {
        DARK, LIGHT
    }

    private String defaultBackupDirectory;
    private int defaultCompressionLevel = 6;
    private boolean defaultCompressionEnabled = true;
    private boolean defaultEncryptionEnabled = false;
    private int defaultRetentionKeepLatest = 5;
    private int defaultRetentionDailyDays = 7;
    private int defaultRetentionWeeklyDays = 28;
    private int defaultRetentionMonthlyDays = 180;
    private boolean notificationsEnabled = true;
    private boolean notifyOnSuccess = true;
    private boolean notifyOnWarningsAndErrors = true;
    private boolean schedulerEnabled = true;
    private boolean verifyAfterBackup = true;
    private ThemeMode themeMode = ThemeMode.DARK;
    private String logLevel = "INFO";
    private String tempDirectory;
    private int maxVersionsPerFile = 10;

    public AppSettings() {
        Path base = Paths.get(System.getProperty("user.home"), "RestoreXProBackups");
        this.defaultBackupDirectory = base.toString();
        this.tempDirectory = Paths.get(System.getProperty("user.home"), ".restorexpro", "temp").toString();
    }

    public String getDefaultBackupDirectory() {
        return defaultBackupDirectory;
    }

    public void setDefaultBackupDirectory(String defaultBackupDirectory) {
        this.defaultBackupDirectory = defaultBackupDirectory;
    }

    public int getDefaultCompressionLevel() {
        return defaultCompressionLevel;
    }

    public void setDefaultCompressionLevel(int defaultCompressionLevel) {
        this.defaultCompressionLevel = Math.max(0, Math.min(9, defaultCompressionLevel));
    }

    public boolean isDefaultCompressionEnabled() {
        return defaultCompressionEnabled;
    }

    public void setDefaultCompressionEnabled(boolean defaultCompressionEnabled) {
        this.defaultCompressionEnabled = defaultCompressionEnabled;
    }

    public boolean isDefaultEncryptionEnabled() {
        return defaultEncryptionEnabled;
    }

    public void setDefaultEncryptionEnabled(boolean defaultEncryptionEnabled) {
        this.defaultEncryptionEnabled = defaultEncryptionEnabled;
    }

    public int getDefaultRetentionKeepLatest() {
        return defaultRetentionKeepLatest;
    }

    public void setDefaultRetentionKeepLatest(int defaultRetentionKeepLatest) {
        this.defaultRetentionKeepLatest = Math.max(1, defaultRetentionKeepLatest);
    }

    public int getDefaultRetentionDailyDays() {
        return defaultRetentionDailyDays;
    }

    public void setDefaultRetentionDailyDays(int defaultRetentionDailyDays) {
        this.defaultRetentionDailyDays = Math.max(0, defaultRetentionDailyDays);
    }

    public int getDefaultRetentionWeeklyDays() {
        return defaultRetentionWeeklyDays;
    }

    public void setDefaultRetentionWeeklyDays(int defaultRetentionWeeklyDays) {
        this.defaultRetentionWeeklyDays = Math.max(0, defaultRetentionWeeklyDays);
    }

    public int getDefaultRetentionMonthlyDays() {
        return defaultRetentionMonthlyDays;
    }

    public void setDefaultRetentionMonthlyDays(int defaultRetentionMonthlyDays) {
        this.defaultRetentionMonthlyDays = Math.max(0, defaultRetentionMonthlyDays);
    }

    public boolean isNotificationsEnabled() {
        return notificationsEnabled;
    }

    public void setNotificationsEnabled(boolean notificationsEnabled) {
        this.notificationsEnabled = notificationsEnabled;
    }

    public boolean isNotifyOnSuccess() {
        return notifyOnSuccess;
    }

    public void setNotifyOnSuccess(boolean notifyOnSuccess) {
        this.notifyOnSuccess = notifyOnSuccess;
    }

    public boolean isNotifyOnWarningsAndErrors() {
        return notifyOnWarningsAndErrors;
    }

    public void setNotifyOnWarningsAndErrors(boolean notifyOnWarningsAndErrors) {
        this.notifyOnWarningsAndErrors = notifyOnWarningsAndErrors;
    }

    public boolean isSchedulerEnabled() {
        return schedulerEnabled;
    }

    public void setSchedulerEnabled(boolean schedulerEnabled) {
        this.schedulerEnabled = schedulerEnabled;
    }

    public boolean isVerifyAfterBackup() {
        return verifyAfterBackup;
    }

    public void setVerifyAfterBackup(boolean verifyAfterBackup) {
        this.verifyAfterBackup = verifyAfterBackup;
    }

    public ThemeMode getThemeMode() {
        return themeMode;
    }

    public void setThemeMode(ThemeMode themeMode) {
        this.themeMode = themeMode == null ? ThemeMode.DARK : themeMode;
    }

    public String getLogLevel() {
        return logLevel;
    }

    public void setLogLevel(String logLevel) {
        this.logLevel = logLevel;
    }

    public String getTempDirectory() {
        return tempDirectory;
    }

    public void setTempDirectory(String tempDirectory) {
        this.tempDirectory = tempDirectory;
    }

    public int getMaxVersionsPerFile() {
        return maxVersionsPerFile;
    }

    public void setMaxVersionsPerFile(int maxVersionsPerFile) {
        this.maxVersionsPerFile = Math.max(1, maxVersionsPerFile);
    }
}
