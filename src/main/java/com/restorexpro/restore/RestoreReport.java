package com.restorexpro.restore;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class RestoreReport {
    private String id = UUID.randomUUID().toString();
    private String sessionId;
    private String jobName;
    private String targetPath;
    private boolean restoreToOriginal;
    private ConflictResolution conflictPolicy;
    private long filesRestored;
    private long filesSkipped;
    private long filesRenamed;
    private long filesFailed;
    private long bytesRestored;
    private String status;
    private long startedAt;
    private long completedAt;
    private List<String> logMessages = new ArrayList<>();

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

    public String getJobName() {
        return jobName;
    }

    public void setJobName(String jobName) {
        this.jobName = jobName;
    }

    public String getTargetPath() {
        return targetPath;
    }

    public void setTargetPath(String targetPath) {
        this.targetPath = targetPath;
    }

    public boolean isRestoreToOriginal() {
        return restoreToOriginal;
    }

    public void setRestoreToOriginal(boolean restoreToOriginal) {
        this.restoreToOriginal = restoreToOriginal;
    }

    public ConflictResolution getConflictPolicy() {
        return conflictPolicy;
    }

    public void setConflictPolicy(ConflictResolution conflictPolicy) {
        this.conflictPolicy = conflictPolicy;
    }

    public long getFilesRestored() {
        return filesRestored;
    }

    public void setFilesRestored(long filesRestored) {
        this.filesRestored = filesRestored;
    }

    public long getFilesSkipped() {
        return filesSkipped;
    }

    public void setFilesSkipped(long filesSkipped) {
        this.filesSkipped = filesSkipped;
    }

    public long getFilesRenamed() {
        return filesRenamed;
    }

    public void setFilesRenamed(long filesRenamed) {
        this.filesRenamed = filesRenamed;
    }

    public long getFilesFailed() {
        return filesFailed;
    }

    public void setFilesFailed(long filesFailed) {
        this.filesFailed = filesFailed;
    }

    public long getBytesRestored() {
        return bytesRestored;
    }

    public void setBytesRestored(long bytesRestored) {
        this.bytesRestored = bytesRestored;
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

    public List<String> getLogMessages() {
        return logMessages;
    }

    public void setLogMessages(List<String> logMessages) {
        this.logMessages = logMessages == null ? new ArrayList<>() : logMessages;
    }
}
