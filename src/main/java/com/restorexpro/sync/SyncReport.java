package com.restorexpro.sync;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class SyncReport {
    private String id = UUID.randomUUID().toString();
    private String name;
    private String sourcePath;
    private String targetPath;
    private SyncMode mode;
    private String excludePatterns;
    private long filesCopied;
    private long filesUpdated;
    private long filesDeleted;
    private long conflictsDetected;
    private long conflictsUnresolved;
    private String status;
    private long startedAt;
    private long completedAt;
    private List<String> details = new ArrayList<>();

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

    public String getSourcePath() {
        return sourcePath;
    }

    public void setSourcePath(String sourcePath) {
        this.sourcePath = sourcePath;
    }

    public String getTargetPath() {
        return targetPath;
    }

    public void setTargetPath(String targetPath) {
        this.targetPath = targetPath;
    }

    public SyncMode getMode() {
        return mode;
    }

    public void setMode(SyncMode mode) {
        this.mode = mode;
    }

    public String getExcludePatterns() {
        return excludePatterns;
    }

    public void setExcludePatterns(String excludePatterns) {
        this.excludePatterns = excludePatterns;
    }

    public long getFilesCopied() {
        return filesCopied;
    }

    public void setFilesCopied(long filesCopied) {
        this.filesCopied = filesCopied;
    }

    public long getFilesUpdated() {
        return filesUpdated;
    }

    public void setFilesUpdated(long filesUpdated) {
        this.filesUpdated = filesUpdated;
    }

    public long getFilesDeleted() {
        return filesDeleted;
    }

    public void setFilesDeleted(long filesDeleted) {
        this.filesDeleted = filesDeleted;
    }

    public long getConflictsDetected() {
        return conflictsDetected;
    }

    public void setConflictsDetected(long conflictsDetected) {
        this.conflictsDetected = conflictsDetected;
    }

    public long getConflictsUnresolved() {
        return conflictsUnresolved;
    }

    public void setConflictsUnresolved(long conflictsUnresolved) {
        this.conflictsUnresolved = conflictsUnresolved;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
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

    public List<String> getDetails() {
        return details;
    }

    public void setDetails(List<String> details) {
        this.details = details == null ? new ArrayList<>() : details;
    }
}
