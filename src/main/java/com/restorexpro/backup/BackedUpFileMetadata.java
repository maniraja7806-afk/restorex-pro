package com.restorexpro.backup;

import java.util.UUID;

public class BackedUpFileMetadata {
    private String id;
    private String sessionId;
    private String jobId;
    private String sourceRoot;
    private String relativePath;
    private String fileName;
    private String fileExtension;
    private long fileSize;
    private long lastModifiedMs;
    private String sha256Hash;
    private String entryPath;
    private FileChangeType changeType;
    private long backedUpAt;

    public BackedUpFileMetadata() {
        this.id = UUID.randomUUID().toString();
        this.backedUpAt = System.currentTimeMillis();
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getSessionId() {
        return sessionId;
    }

    public void setSessionId(String sessionId) {
        this.sessionId = sessionId;
    }

    public String getJobId() {
        return jobId;
    }

    public void setJobId(String jobId) {
        this.jobId = jobId;
    }

    public String getSourceRoot() {
        return sourceRoot;
    }

    public void setSourceRoot(String sourceRoot) {
        this.sourceRoot = sourceRoot;
    }

    public String getRelativePath() {
        return relativePath;
    }

    public void setRelativePath(String relativePath) {
        this.relativePath = relativePath;
    }

    public String getFileName() {
        return fileName;
    }

    public void setFileName(String fileName) {
        this.fileName = fileName;
    }

    public String getFileExtension() {
        return fileExtension;
    }

    public void setFileExtension(String fileExtension) {
        this.fileExtension = fileExtension;
    }

    public long getFileSize() {
        return fileSize;
    }

    public void setFileSize(long fileSize) {
        this.fileSize = fileSize;
    }

    public long getLastModifiedMs() {
        return lastModifiedMs;
    }

    public void setLastModifiedMs(long lastModifiedMs) {
        this.lastModifiedMs = lastModifiedMs;
    }

    public String getSha256Hash() {
        return sha256Hash;
    }

    public void setSha256Hash(String sha256Hash) {
        this.sha256Hash = sha256Hash;
    }

    public String getEntryPath() {
        return entryPath;
    }

    public void setEntryPath(String entryPath) {
        this.entryPath = entryPath;
    }

    public FileChangeType getChangeType() {
        return changeType;
    }

    public void setChangeType(FileChangeType changeType) {
        this.changeType = changeType;
    }

    public long getBackedUpAt() {
        return backedUpAt;
    }

    public void setBackedUpAt(long backedUpAt) {
        this.backedUpAt = backedUpAt;
    }
}
