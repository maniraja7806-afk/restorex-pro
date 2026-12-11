package com.restorexpro.backup;

import com.restorexpro.retention.RetentionPolicy;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class BackupJob {
    private String id;
    private String name;
    private List<String> sourcePaths = new ArrayList<>();
    private String destinationId;
    private String destinationPath;
    private BackupType backupType = BackupType.FULL;
    private String includePatterns = "";
    private String excludePatterns = "";
    private boolean compressionEnabled = true;
    private int compressionLevel = 6;
    private boolean encryptionEnabled = false;
    private String encryptionSalt;
    private String encryptionVerifier;
    private RetentionPolicy retentionPolicy = new RetentionPolicy();
    private boolean verifyAfterBackup = true;
    private long createdAt;
    private long updatedAt;
    private long lastRunAt;
    private String lastStatus = "NEVER_RUN";

    public BackupJob() {
        long now = System.currentTimeMillis();
        this.id = UUID.randomUUID().toString();
        this.createdAt = now;
        this.updatedAt = now;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public List<String> getSourcePaths() {
        return sourcePaths;
    }

    public void setSourcePaths(List<String> sourcePaths) {
        this.sourcePaths = sourcePaths == null ? new ArrayList<>() : new ArrayList<>(sourcePaths);
    }

    public String getDestinationId() {
        return destinationId;
    }

    public void setDestinationId(String destinationId) {
        this.destinationId = destinationId;
    }

    public String getDestinationPath() {
        return destinationPath;
    }

    public void setDestinationPath(String destinationPath) {
        this.destinationPath = destinationPath;
    }

    public BackupType getBackupType() {
        return backupType;
    }

    public void setBackupType(BackupType backupType) {
        this.backupType = backupType == null ? BackupType.FULL : backupType;
    }

    public String getIncludePatterns() {
        return includePatterns;
    }

    public void setIncludePatterns(String includePatterns) {
        this.includePatterns = includePatterns == null ? "" : includePatterns;
    }

    public String getExcludePatterns() {
        return excludePatterns;
    }

    public void setExcludePatterns(String excludePatterns) {
        this.excludePatterns = excludePatterns == null ? "" : excludePatterns;
    }

    public boolean isCompressionEnabled() {
        return compressionEnabled;
    }

    public void setCompressionEnabled(boolean compressionEnabled) {
        this.compressionEnabled = compressionEnabled;
    }

    public int getCompressionLevel() {
        return compressionLevel;
    }

    public void setCompressionLevel(int compressionLevel) {
        this.compressionLevel = Math.max(0, Math.min(9, compressionLevel));
    }

    public boolean isEncryptionEnabled() {
        return encryptionEnabled;
    }

    public void setEncryptionEnabled(boolean encryptionEnabled) {
        this.encryptionEnabled = encryptionEnabled;
    }

    public String getEncryptionSalt() {
        return encryptionSalt;
    }

    public void setEncryptionSalt(String encryptionSalt) {
        this.encryptionSalt = encryptionSalt;
    }

    public String getEncryptionVerifier() {
        return encryptionVerifier;
    }

    public void setEncryptionVerifier(String encryptionVerifier) {
        this.encryptionVerifier = encryptionVerifier;
    }

    public RetentionPolicy getRetentionPolicy() {
        return retentionPolicy;
    }

    public void setRetentionPolicy(RetentionPolicy retentionPolicy) {
        this.retentionPolicy = retentionPolicy == null ? new RetentionPolicy() : retentionPolicy;
    }

    public boolean isVerifyAfterBackup() {
        return verifyAfterBackup;
    }

    public void setVerifyAfterBackup(boolean verifyAfterBackup) {
        this.verifyAfterBackup = verifyAfterBackup;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(long createdAt) {
        this.createdAt = createdAt;
    }

    public long getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(long updatedAt) {
        this.updatedAt = updatedAt;
    }

    public long getLastRunAt() {
        return lastRunAt;
    }

    public void setLastRunAt(long lastRunAt) {
        this.lastRunAt = lastRunAt;
    }

    public String getLastStatus() {
        return lastStatus;
    }

    public void setLastStatus(String lastStatus) {
        this.lastStatus = lastStatus;
    }

    @Override
    public String toString() {
        return name + " (" + backupType.getDisplayName() + ")";
    }
}
