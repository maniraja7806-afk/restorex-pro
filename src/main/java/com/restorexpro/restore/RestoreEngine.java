package com.restorexpro.restore;

import com.restorexpro.backup.BackedUpFileMetadata;
import com.restorexpro.backup.BackupSession;
import com.restorexpro.backup.BackupSessionStatus;
import com.restorexpro.backup.BackupType;
import com.restorexpro.compression.ArchiveManager;
import com.restorexpro.database.BackupSessionRepository;
import com.restorexpro.database.FileMetadataRepository;
import com.restorexpro.database.RestoreHistoryRepository;
import com.restorexpro.encryption.EncryptionService;
import com.restorexpro.notifications.NotificationSeverity;
import com.restorexpro.notifications.NotificationService;
import com.restorexpro.notifications.NotificationType;
import com.restorexpro.utils.WindowsPathUtils;
import com.restorexpro.versioning.FileVersion;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Restores backed-up files and point-in-time snapshots with conflict detection,
 * never overwriting existing files without explicit authorization.
 */
public class RestoreEngine {

    private static final Logger LOG = LoggerFactory.getLogger(RestoreEngine.class);

    public record RestoreProgress(long processedFiles, long totalFiles, String currentFile, String message) {
    }

    @FunctionalInterface
    public interface ConflictPrompt {
        ConflictResolution resolve(Path existingTarget, BackedUpFileMetadata incoming);
    }

    @FunctionalInterface
    public interface PasswordSupplier {
        char[] supplyPassword(BackupSession session);
    }

    private final BackupSessionRepository sessionRepository;
    private final FileMetadataRepository fileMetadataRepository;
    private final RestoreHistoryRepository restoreHistoryRepository;
    private final ArchiveManager archiveManager;
    private final EncryptionService encryptionService;
    private final NotificationService notificationService;
    private final Path tempDir;

    public RestoreEngine(
            BackupSessionRepository sessionRepository,
            FileMetadataRepository fileMetadataRepository,
            RestoreHistoryRepository restoreHistoryRepository,
            ArchiveManager archiveManager,
            EncryptionService encryptionService,
            NotificationService notificationService,
            Path tempDir) {
        this.sessionRepository = sessionRepository;
        this.fileMetadataRepository = fileMetadataRepository;
        this.restoreHistoryRepository = restoreHistoryRepository;
        this.archiveManager = archiveManager;
        this.encryptionService = encryptionService;
        this.notificationService = notificationService;
        this.tempDir = tempDir;
    }

    /**
     * Builds the effective restorable file list for a session, accounting for FULL, INCREMENTAL, and DIFFERENTIAL chains.
     */
    public List<BackedUpFileMetadata> getRestorableSnapshot(BackupSession session) {
        if (session.getBackupType() == BackupType.FULL) {
            return fileMetadataRepository.findBySessionId(session.getId());
        }
        if (session.getBackupType() == BackupType.DIFFERENTIAL && session.getBaseSessionId() != null) {
            Map<String, BackedUpFileMetadata> merged = new LinkedHashMap<>();
            for (BackedUpFileMetadata m : fileMetadataRepository.findBySessionId(session.getBaseSessionId())) {
                merged.put(m.getSourceRoot() + "|" + m.getRelativePath(), m);
            }
            for (BackedUpFileMetadata m : fileMetadataRepository.findBySessionId(session.getId())) {
                String key = m.getSourceRoot() + "|" + m.getRelativePath();
                switch (m.getChangeType()) {
                    case DELETED -> merged.remove(key);
                    default -> merged.put(key, m);
                }
            }
            return new ArrayList<>(merged.values());
        }
        return new ArrayList<>(fileMetadataRepository.findCatalogSnapshotForJob(
                session.getJobId(), session.getStartedAt()).values());
    }

    public List<Path> detectConflicts(
            List<BackedUpFileMetadata> selectedFiles,
            boolean restoreToOriginal,
            Path customTargetDir,
            boolean preserveFolderStructure) {
        List<Path> conflicts = new ArrayList<>();
        for (BackedUpFileMetadata item : selectedFiles) {
            Path target = computeTargetPath(item, restoreToOriginal, customTargetDir, preserveFolderStructure);
            if (Files.exists(WindowsPathUtils.toLongAwarePath(target))) {
                conflicts.add(target);
            }
        }
        return conflicts;
    }

    public RestoreReport restoreFiles(
            BackupSession primarySession,
            List<BackedUpFileMetadata> filesToRestore,
            boolean restoreToOriginal,
            Path customTargetDir,
            boolean preserveFolderStructure,
            ConflictResolution conflictPolicy,
            ConflictPrompt conflictPrompt,
            PasswordSupplier passwordSupplier,
            Consumer<RestoreProgress> progressCallback) {

        RestoreReport report = new RestoreReport();
        report.setSessionId(primarySession.getId());
        report.setJobName(primarySession.getJobName());
        report.setTargetPath(restoreToOriginal ? "(Original Locations)" : customTargetDir.toAbsolutePath().toString());
        report.setRestoreToOriginal(restoreToOriginal);
        report.setConflictPolicy(conflictPolicy);
        report.setStartedAt(System.currentTimeMillis());

        Map<String, BackupSession> sessionCache = new HashMap<>();
        Map<String, Path> decryptedTempZips = new HashMap<>();
        long total = filesToRestore.size();
        long index = 0;

        try {
            Files.createDirectories(tempDir);

            for (BackedUpFileMetadata item : filesToRestore) {
                index++;
                if (progressCallback != null) {
                    progressCallback.accept(new RestoreProgress(index, total, item.getRelativePath(),
                            "Restoring " + item.getRelativePath()));
                }

                BackupSession sourceSession = sessionCache.computeIfAbsent(item.getSessionId(),
                        sid -> sessionRepository.findById(sid).orElse(null));
                if (sourceSession == null || sourceSession.getStatus() != BackupSessionStatus.COMPLETED) {
                    report.setFilesFailed(report.getFilesFailed() + 1);
                    report.getLogMessages().add("FAILED (missing/incomplete session): " + item.getRelativePath());
                    continue;
                }

                Path target = computeTargetPath(item, restoreToOriginal, customTargetDir, preserveFolderStructure);
                Path safeTarget = WindowsPathUtils.toLongAwarePath(target);

                if (Files.exists(safeTarget)) {
                    ConflictResolution decision = conflictPolicy;
                    if (decision == ConflictResolution.ASK) {
                        decision = conflictPrompt != null
                                ? conflictPrompt.resolve(target, item)
                                : ConflictResolution.SKIP;
                    }
                    if (decision == ConflictResolution.SKIP) {
                        report.setFilesSkipped(report.getFilesSkipped() + 1);
                        report.getLogMessages().add("SKIPPED (exists): " + target);
                        continue;
                    } else if (decision == ConflictResolution.RENAME) {
                        target = generateUniqueName(target);
                        safeTarget = WindowsPathUtils.toLongAwarePath(target);
                        report.setFilesRenamed(report.getFilesRenamed() + 1);
                        report.getLogMessages().add("RENAMED to: " + target);
                    }
                }

                try {
                    Path parent = safeTarget.getParent();
                    if (parent != null) {
                        Files.createDirectories(parent);
                    }
                    extractSingleItem(sourceSession, item, safeTarget, decryptedTempZips, passwordSupplier);
                    report.setFilesRestored(report.getFilesRestored() + 1);
                    report.setBytesRestored(report.getBytesRestored() + Files.size(safeTarget));
                } catch (Exception ex) {
                    LOG.error("Failed restoring {}", item.getRelativePath(), ex);
                    report.setFilesFailed(report.getFilesFailed() + 1);
                    report.getLogMessages().add("FAILED (" + ex.getMessage() + "): " + item.getRelativePath());
                }
            }

            report.setStatus(report.getFilesFailed() > 0 ? "COMPLETED_WITH_ERRORS" : "COMPLETED");
        } catch (Exception ex) {
            report.setStatus("FAILED");
            report.getLogMessages().add("Fatal restore error: " + ex.getMessage());
        } finally {
            for (Path tmp : decryptedTempZips.values()) {
                try {
                    Files.deleteIfExists(tmp);
                } catch (IOException ignored) {
                }
            }
            report.setCompletedAt(System.currentTimeMillis());
            restoreHistoryRepository.save(report);
            if (notificationService != null) {
                notificationService.notify(
                        NotificationType.RESTORE_COMPLETED,
                        report.getFilesFailed() > 0 ? NotificationSeverity.WARNING : NotificationSeverity.SUCCESS,
                        "Restore " + report.getStatus() + ": " + primarySession.getJobName(),
                        String.format("Restored: %d, Skipped: %d, Renamed: %d, Failed: %d",
                                report.getFilesRestored(), report.getFilesSkipped(),
                                report.getFilesRenamed(), report.getFilesFailed())
                );
            }
        }
        return report;
    }

    public RestoreReport restoreVersion(
            FileVersion version,
            boolean restoreToOriginal,
            Path customTargetDir,
            ConflictResolution conflictPolicy,
            ConflictPrompt conflictPrompt,
            PasswordSupplier passwordSupplier) {
        BackupSession session = sessionRepository.findById(version.getSessionId())
                .orElseThrow(() -> new IllegalStateException("Session not found for version: " + version.getSessionId()));
        BackedUpFileMetadata meta = new BackedUpFileMetadata();
        meta.setSessionId(version.getSessionId());
        meta.setJobId(version.getJobId());
        meta.setSourceRoot(version.getSourceRoot());
        meta.setRelativePath(version.getRelativePath());
        meta.setFileName(Path.of(version.getRelativePath()).getFileName().toString());
        meta.setFileSize(version.getFileSize());
        meta.setLastModifiedMs(version.getLastModifiedMs());
        meta.setSha256Hash(version.getSha256Hash());
        meta.setEntryPath(version.getEntryPath());
        return restoreFiles(session, List.of(meta), restoreToOriginal, customTargetDir, true,
                conflictPolicy, conflictPrompt, passwordSupplier, null);
    }

    private void extractSingleItem(
            BackupSession session,
            BackedUpFileMetadata item,
            Path safeTarget,
            Map<String, Path> decryptedTempZips,
            PasswordSupplier passwordSupplier) throws IOException {
        Path artifact = Path.of(session.getArtifactPath());
        if (!Files.exists(artifact)) {
            throw new IOException("Backup artifact missing: " + artifact);
        }

        if (session.isCompressed()) {
            Path zipPath = artifact;
            if (session.isEncrypted()) {
                zipPath = decryptedTempZips.get(session.getId());
                if (zipPath == null) {
                    char[] pw = passwordSupplier != null ? passwordSupplier.supplyPassword(session) : null;
                    if (pw == null || pw.length == 0) {
                        throw new IOException("Decryption password required for session " + session.getId());
                    }
                    Path tmp = tempDir.resolve("restore_" + session.getId() + ".zip");
                    encryptionService.decryptFile(artifact, tmp, pw);
                    decryptedTempZips.put(session.getId(), tmp);
                    zipPath = tmp;
                }
            }
            archiveManager.extractSingleEntry(zipPath, item.getEntryPath(), safeTarget);
        } else {
            Path stored = WindowsPathUtils.resolveSafely(artifact, item.getEntryPath());
            if (session.isEncrypted()) {
                Path encFile = Path.of(stored + ".rxenc");
                char[] pw = passwordSupplier != null ? passwordSupplier.supplyPassword(session) : null;
                if (pw == null || pw.length == 0) {
                    throw new IOException("Decryption password required for encrypted backup");
                }
                encryptionService.decryptFile(encFile, safeTarget, pw);
            } else {
                Files.copy(WindowsPathUtils.toLongAwarePath(stored), safeTarget, StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    private Path computeTargetPath(BackedUpFileMetadata item, boolean restoreToOriginal,
                                     Path customTargetDir, boolean preserveFolderStructure) {
        if (restoreToOriginal) {
            return WindowsPathUtils.resolveSafely(Path.of(item.getSourceRoot()), item.getRelativePath());
        }
        if (preserveFolderStructure) {
            return WindowsPathUtils.resolveSafely(customTargetDir, item.getEntryPath());
        }
        return WindowsPathUtils.resolveSafely(customTargetDir, item.getFileName());
    }

    private Path generateUniqueName(Path original) {
        String name = original.getFileName().toString();
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : "";
        Path parent = original.getParent();
        int counter = 1;
        Path candidate;
        do {
            String nextName = base + " (restored " + counter + ")" + ext;
            candidate = parent != null ? parent.resolve(nextName) : Path.of(nextName);
            counter++;
        } while (Files.exists(WindowsPathUtils.toLongAwarePath(candidate)));
        return candidate;
    }
}
