package com.restorexpro.backup;

import java.util.UUID;

public class BackupSession {
    private String id;
    private String jobId;
    private String jobName;
    private BackupType backupType;
    private String baseSessionId;
    private BackupSessionStatus status = BackupSessionStatus.RUNNING;
    private String destinationPath;
    private String artifactPath;
    private boolean compressed = true;
    private boolean encrypted = false;
    private String encryptionSalt;
    private String encryptionNonce;
    private long totalFiles;
    private long processedFiles;
    private long skippedFiles;
    private long failedFiles;
    private long totalBytes;
    private long storedBytes;
    private String manifestHash;
    private boolean verified;
    private long lastVerifiedAt;
    private long startedAt;
    private long completedAt;
    private String errorMessage;

    public BackupSession() {
        this.id = UUID.randomUUID().toString();
        this.startedAt = System.currentTimeMillis();
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getJobId() {
        return jobId;
    }

    public void setJobId(String jobId) {
        this.jobId = jobId;
    }

    public String getJobName() {
        return jobName;
    }

    public void setJobName(String jobName) {
        this.jobName = jobName;
    }

    public BackupType getBackupType() {
        return backupType;
    }

    public void setBackupType(BackupType backupType) {
        this.backupType = backupType;
    }

    public String getBaseSessionId() {
        return baseSessionId;
    }

    public void setBaseSessionId(String baseSessionId) {
        this.baseSessionId = baseSessionId;
    }

    public BackupSessionStatus getStatus() {
        return status;
    }

    public void setStatus(BackupSessionStatus status) {
        this.status = status;
    }

    public String getDestinationPath() {
        return destinationPath;
    }

    public void setDestinationPath(String destinationPath) {
        this.destinationPath = destinationPath;
    }

    public String getArtifactPath() {
        return artifactPath;
    }

    public void setArtifactPath(String artifactPath) {
        this.artifactPath = artifactPath;
    }

    public boolean isCompressed() {
        return compressed;
    }

    public void setCompressed(boolean compressed) {
        this.compressed = compressed;
    }

    public boolean isEncrypted() {
        return encrypted;
    }

    public void setEncrypted(boolean encrypted) {
        this.encrypted = encrypted;
    }

    public String getEncryptionSalt() {
        return encryptionSalt;
    }

    public void setEncryptionSalt(String encryptionSalt) {
        this.encryptionSalt = encryptionSalt;
    }

    public String getEncryptionNonce() {
        return encryptionNonce;
    }

    public void setEncryptionNonce(String encryptionNonce) {
        this.encryptionNonce = encryptionNonce;
    }

    public long getTotalFiles() {
        return totalFiles;
    }

    public void setTotalFiles(long totalFiles) {
        this.totalFiles = totalFiles;
    }

    public long getProcessedFiles() {
        return processedFiles;
    }

    public void setProcessedFiles(long processedFiles) {
        this.processedFiles = processedFiles;
    }

    public long getSkippedFiles() {
        return skippedFiles;
    }

    public void setSkippedFiles(long skippedFiles) {
        this.skippedFiles = skippedFiles;
    }

    public long getFailedFiles() {
        return failedFiles;
    }

    public void setFailedFiles(long failedFiles) {
        this.failedFiles = failedFiles;
    }

    public long getTotalBytes() {
        return totalBytes;
    }

    public void setTotalBytes(long totalBytes) {
        this.totalBytes = totalBytes;
    }

    public long getStoredBytes() {
        return storedBytes;
    }

    public void setStoredBytes(long storedBytes) {
        this.storedBytes = storedBytes;
    }

    public String getManifestHash() {
        return manifestHash;
    }

    public void setManifestHash(String manifestHash) {
        this.manifestHash = manifestHash;
    }

    public boolean isVerified() {
        return verified;
    }

    public void setVerified(boolean verified) {
        this.verified = verified;
    }

    public long getLastVerifiedAt() {
        return lastVerifiedAt;
    }

    public void setLastVerifiedAt(long lastVerifiedAt) {
        this.lastVerifiedAt = lastVerifiedAt;
    }

    public long getStartedAt() {
        return startedAt;
    }

    public void setStartedAt(long startedAt) {
        this.startedAt = startedAt;
    }

    public long getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(long completedAt) {
        this.completedAt = completedAt;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }
}
