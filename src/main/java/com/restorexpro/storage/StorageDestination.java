package com.restorexpro.storage;

import java.util.UUID;

public class StorageDestination {
    private String id;
    private String label;
    private String path;
    private DestinationType destinationType;
    private boolean available;
    private long totalBytes;
    private long freeBytes;
    private long lastCheckedAt;
    private long createdAt;

    public StorageDestination() {
        this.id = UUID.randomUUID().toString();
        this.createdAt = System.currentTimeMillis();
    }

    public StorageDestination(String label, String path, DestinationType destinationType) {
        this();
        this.label = label;
        this.path = path;
        this.destinationType = destinationType;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getLabel() {
        return label;
    }

    public void setLabel(String label) {
        this.label = label;
    }

    public String getPath() {
        return path;
    }

    public void setPath(String path) {
        this.path = path;
    }

    public DestinationType getDestinationType() {
        return destinationType;
    }

    public void setDestinationType(DestinationType destinationType) {
        this.destinationType = destinationType;
    }

    public boolean isAvailable() {
        return available;
    }

    public void setAvailable(boolean available) {
        this.available = available;
    }

    public long getTotalBytes() {
        return totalBytes;
    }

    public void setTotalBytes(long totalBytes) {
        this.totalBytes = totalBytes;
    }

    public long getFreeBytes() {
        return freeBytes;
    }

    public void setFreeBytes(long freeBytes) {
        this.freeBytes = freeBytes;
    }

    public long getLastCheckedAt() {
        return lastCheckedAt;
    }

    public void setLastCheckedAt(long lastCheckedAt) {
        this.lastCheckedAt = lastCheckedAt;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(long createdAt) {
        this.createdAt = createdAt;
    }

    public long getUsedBytes() {
        return Math.max(0L, totalBytes - freeBytes);
    }

    @Override
    public String toString() {
        return label + " (" + path + ")";
    }
}
