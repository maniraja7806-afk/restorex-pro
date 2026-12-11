package com.restorexpro.sync;

public class SyncItem {
    private String relativePath;
    private SyncAction proposedAction;
    private long sourceSize;
    private long targetSize;
    private long sourceModifiedMs;
    private long targetModifiedMs;
    private String sourceHash;
    private String targetHash;
    private String reason;
    private ConflictStrategy resolvedStrategy;

    public String getRelativePath() {
        return relativePath;
    }

    public void setRelativePath(String relativePath) {
        this.relativePath = relativePath;
    }

    public SyncAction getProposedAction() {
        return proposedAction;
    }

    public void setProposedAction(SyncAction proposedAction) {
        this.proposedAction = proposedAction;
    }

    public long getSourceSize() {
        return sourceSize;
    }

    public void setSourceSize(long sourceSize) {
        this.sourceSize = sourceSize;
    }

    public long getTargetSize() {
        return targetSize;
    }

    public void setTargetSize(long targetSize) {
        this.targetSize = targetSize;
    }

    public long getSourceModifiedMs() {
        return sourceModifiedMs;
    }

    public void setSourceModifiedMs(long sourceModifiedMs) {
        this.sourceModifiedMs = sourceModifiedMs;
    }

    public long getTargetModifiedMs() {
        return targetModifiedMs;
    }

    public void setTargetModifiedMs(long targetModifiedMs) {
        this.targetModifiedMs = targetModifiedMs;
    }

    public String getSourceHash() {
        return sourceHash;
    }

    public void setSourceHash(String sourceHash) {
        this.sourceHash = sourceHash;
    }

    public String getTargetHash() {
        return targetHash;
    }

    public void setTargetHash(String targetHash) {
        this.targetHash = targetHash;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public ConflictStrategy getResolvedStrategy() {
        return resolvedStrategy;
    }

    public void setResolvedStrategy(ConflictStrategy resolvedStrategy) {
        this.resolvedStrategy = resolvedStrategy;
    }
}
