package com.restorexpro.backup;

public record BackupProgress(
        String sessionId,
        String jobName,
        BackupSessionStatus status,
        String currentFile,
        long processedFiles,
        long totalFiles,
        long skippedFiles,
        long failedFiles,
        long processedBytes,
        long totalBytes,
        double bytesPerSecond,
        String phaseMessage
) {
    public double getFraction() {
        if (totalBytes > 0) {
            return Math.min(1.0, Math.max(0.0, (double) processedBytes / totalBytes));
        }
        if (totalFiles > 0) {
            return Math.min(1.0, Math.max(0.0, (double) processedFiles / totalFiles));
        }
        return 0.0;
    }
}
