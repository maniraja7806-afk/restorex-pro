package com.restorexpro.sync;

import java.util.ArrayList;
import java.util.List;

public class SyncPlan {
    private String name;
    private String sourcePath;
    private String targetPath;
    private SyncMode mode;
    private String excludePatterns;
    private List<SyncItem> items = new ArrayList<>();
    private long createdAt = System.currentTimeMillis();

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

    public List<SyncItem> getItems() {
        return items;
    }

    public void setItems(List<SyncItem> items) {
        this.items = items == null ? new ArrayList<>() : items;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public long countByAction(SyncAction action) {
        return items.stream().filter(i -> i.getProposedAction() == action).count();
    }
}
