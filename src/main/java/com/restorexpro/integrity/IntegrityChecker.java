package com.restorexpro.integrity;

import com.restorexpro.backup.BackedUpFileMetadata;
import com.restorexpro.backup.BackupSession;
import com.restorexpro.backup.BackupSessionStatus;
import com.restorexpro.backup.FileChangeType;
import com.restorexpro.compression.ArchiveManager;
import com.restorexpro.database.BackupSessionRepository;
import com.restorexpro.database.FileMetadataRepository;
import com.restorexpro.database.IntegrityReportRepository;
import com.restorexpro.encryption.EncryptionService;
import com.restorexpro.notifications.NotificationSeverity;
import com.restorexpro.notifications.NotificationService;
import com.restorexpro.notifications.NotificationType;
import com.restorexpro.utils.WindowsPathUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * Verifies backup archive integrity, file SHA-256 digests, and source-vs-backup consistency without restoring.
 */
public class IntegrityChecker {

    private static final Logger LOG = LoggerFactory.getLogger(IntegrityChecker.class);

    private final ArchiveManager archiveManager;
    private final EncryptionService encryptionService;
    private final FileMetadataRepository fileMetadataRepository;
    private final BackupSessionRepository sessionRepository;
    private final IntegrityReportRepository reportRepository;
    private final NotificationService notificationService;
    private final Path tempDir;

    public IntegrityChecker(
            ArchiveManager archiveManager,
            EncryptionService encryptionService,
            FileMetadataRepository fileMetadataRepository,
            BackupSessionRepository sessionRepository,
            IntegrityReportRepository reportRepository,
            NotificationService notificationService,
            Path tempDir) {
        this.archiveManager = archiveManager;
        this.encryptionService = encryptionService;
        this.fileMetadataRepository = fileMetadataRepository;
        this.sessionRepository = sessionRepository;
        this.reportRepository = reportRepository;
        this.notificationService = notificationService;
        this.tempDir = tempDir;
    }

    /**
     * Verifies a backup session's stored artifact (encrypted or plain ZIP or raw folder) against SHA-256 catalog metadata.
     */
    public IntegrityReport verifySession(BackupSession session, char[] password) {
        IntegrityReport report = new IntegrityReport();
        report.setSessionId(session.getId());
        report.setJobName(session.getJobName());
        report.setCheckType("ARCHIVE_AND_HASH");

        if (session.getStatus() != BackupSessionStatus.COMPLETED) {
            report.setStatus(IntegrityStatus.FAILED);
            report.getIssues().add(new IntegrityIssue("-", "INCOMPLETE_SESSION", "", "",
                    "Session status is " + session.getStatus() + "; cannot mark incomplete backup as verified."));
            reportRepository.save(report);
            return report;
        }

        if (session.getArtifactPath() == null || session.getArtifactPath().isBlank()) {
            report.setStatus(IntegrityStatus.FAILED);
            report.getIssues().add(new IntegrityIssue("-", "MISSING_ARTIFACT", "", "", "Session has no backup artifact path."));
            reportRepository.save(report);
            return report;
        }

        Path artifact = Path.of(session.getArtifactPath());
        if (!Files.exists(artifact)) {
            report.setStatus(IntegrityStatus.MISSING_FILES);
            report.setMissingCount(1);
            report.getIssues().add(new IntegrityIssue(artifact.toString(), "MISSING_ARTIFACT", "", "",
                    "Backup artifact not found on destination: " + artifact));
            reportRepository.save(report);
            notifyFailure(session, "Backup artifact missing: " + artifact);
            return report;
        }

        List<BackedUpFileMetadata> expectedFiles = fileMetadataRepository.findBySessionId(session.getId()).stream()
                .filter(f -> f.getChangeType() != FileChangeType.DELETED)
                .toList();

        Path tempDecryptedZip = null;
        try {
            if (session.isCompressed()) {
                Path zipToCheck = artifact;
                if (session.isEncrypted()) {
                    Files.createDirectories(tempDir);
                    tempDecryptedZip = tempDir.resolve("verify_" + session.getId() + ".zip");
                    encryptionService.decryptFile(artifact, tempDecryptedZip, password);
                    zipToCheck = tempDecryptedZip;
                }
                Map<String, String> actualHashes = archiveManager.computeArchiveEntryHashes(zipToCheck);
                evaluateHashes(expectedFiles, actualHashes::get, report);
            } else {
                // Uncompressed directory mode (encrypted or plain files inside artifact folder)
                evaluateHashes(expectedFiles, entryPath -> {
                    Path stored = WindowsPathUtils.resolveSafely(artifact, entryPath);
                    if (session.isEncrypted()) {
                        Path encFile = Path.of(stored + ".rxenc");
                        if (!Files.exists(encFile)) {
                            return null;
                        }
                        Path tmpFile = tempDir.resolve("vf_" + System.nanoTime());
                        try {
                            Files.createDirectories(tempDir);
                            encryptionService.decryptFile(encFile, tmpFile, password);
                            return HashUtils.sha256(tmpFile);
                        } finally {
                            Files.deleteIfExists(tmpFile);
                        }
                    } else {
                        if (!Files.exists(stored)) {
                            return null;
                        }
                        return HashUtils.sha256(stored);
                    }
                }, report);
            }

            if (report.getCorruptedCount() > 0) {
                report.setStatus(IntegrityStatus.CORRUPTED);
            } else if (report.getMissingCount() > 0) {
                report.setStatus(IntegrityStatus.MISSING_FILES);
            } else {
                report.setStatus(IntegrityStatus.VERIFIED);
                session.setVerified(true);
                session.setLastVerifiedAt(System.currentTimeMillis());
                sessionRepository.save(session);
            }
        } catch (Exception ex) {
            LOG.error("Integrity verification failed for session {}", session.getId(), ex);
            report.setStatus(IntegrityStatus.CORRUPTED);
            report.setCorruptedCount(report.getCorruptedCount() + 1);
            report.getIssues().add(new IntegrityIssue("-", "VERIFICATION_ERROR", "", "", ex.getMessage()));
        } finally {
            if (tempDecryptedZip != null) {
                try {
                    Files.deleteIfExists(tempDecryptedZip);
                } catch (IOException ignored) {
                }
            }
        }

        reportRepository.save(report);
        if (report.getStatus() != IntegrityStatus.VERIFIED) {
            notifyFailure(session, "Integrity status: " + report.getStatus()
                    + " (Missing: " + report.getMissingCount() + ", Corrupted: " + report.getCorruptedCount() + ")");
        }
        return report;
    }

    /**
     * Compares live source files against the backup catalog for the given session.
     */
    public IntegrityReport compareSourceVsBackup(BackupSession session) {
        IntegrityReport report = new IntegrityReport();
        report.setSessionId(session.getId());
        report.setJobName(session.getJobName());
        report.setCheckType("SOURCE_VS_BACKUP");

        List<BackedUpFileMetadata> expected = fileMetadataRepository.findBySessionId(session.getId()).stream()
                .filter(f -> f.getChangeType() != FileChangeType.DELETED)
                .toList();

        for (BackedUpFileMetadata item : expected) {
            report.setTotalChecked(report.getTotalChecked() + 1);
            Path sourceFile = Path.of(item.getSourceRoot()).resolve(item.getRelativePath());
            if (!Files.exists(sourceFile)) {
                report.setMissingCount(report.getMissingCount() + 1);
                report.getIssues().add(new IntegrityIssue(
                        item.getRelativePath(),
                        "MISSING_IN_SOURCE",
                        item.getSha256Hash(),
                        "",
                        "File exists in backup but is missing from source: " + sourceFile));
                continue;
            }
            try {
                String currentHash = HashUtils.sha256(sourceFile);
                if (!currentHash.equalsIgnoreCase(item.getSha256Hash())) {
                    report.setModifiedCount(report.getModifiedCount() + 1);
                    report.getIssues().add(new IntegrityIssue(
                            item.getRelativePath(),
                            "MODIFIED_IN_SOURCE",
                            item.getSha256Hash(),
                            currentHash,
                            "Live source file differs from backed-up version."));
                } else {
                    report.setValidCount(report.getValidCount() + 1);
                }
            } catch (IOException ex) {
                report.setCorruptedCount(report.getCorruptedCount() + 1);
                report.getIssues().add(new IntegrityIssue(
                        item.getRelativePath(),
                        "READ_ERROR",
                        item.getSha256Hash(),
                        "",
                        ex.getMessage()));
            }
        }

        if (report.getCorruptedCount() > 0) {
            report.setStatus(IntegrityStatus.CORRUPTED);
        } else if (report.getMissingCount() > 0) {
            report.setStatus(IntegrityStatus.MISSING_FILES);
        } else if (report.getModifiedCount() > 0) {
            report.setStatus(IntegrityStatus.MODIFIED_FILES);
        } else {
            report.setStatus(IntegrityStatus.VERIFIED);
        }
        reportRepository.save(report);
        return report;
    }

    @FunctionalInterface
    private interface HashResolver {
        String resolve(String entryPath) throws IOException;
    }

    private void evaluateHashes(List<BackedUpFileMetadata> expectedFiles, HashResolver resolver, IntegrityReport report) {
        for (BackedUpFileMetadata meta : expectedFiles) {
            report.setTotalChecked(report.getTotalChecked() + 1);
            try {
                String actualHash = resolver.resolve(meta.getEntryPath());
                if (actualHash == null) {
                    report.setMissingCount(report.getMissingCount() + 1);
                    report.getIssues().add(new IntegrityIssue(
                            meta.getRelativePath(),
                            "MISSING_IN_BACKUP",
                            meta.getSha256Hash(),
                            "",
                            "Entry missing from backup storage: " + meta.getEntryPath()));
                } else if (!actualHash.equalsIgnoreCase(meta.getSha256Hash())) {
                    report.setCorruptedCount(report.getCorruptedCount() + 1);
                    report.getIssues().add(new IntegrityIssue(
                            meta.getRelativePath(),
                            "HASH_MISMATCH",
                            meta.getSha256Hash(),
                            actualHash,
                            "SHA-256 digest mismatch for backup entry: " + meta.getEntryPath()));
                } else {
                    report.setValidCount(report.getValidCount() + 1);
                }
            } catch (IOException ex) {
                report.setCorruptedCount(report.getCorruptedCount() + 1);
                report.getIssues().add(new IntegrityIssue(
                        meta.getRelativePath(),
                        "CORRUPTED_ENTRY",
                        meta.getSha256Hash(),
                        "",
                        ex.getMessage()));
            }
        }
    }

    private void notifyFailure(BackupSession session, String detail) {
        if (notificationService != null) {
            notificationService.notify(
                    NotificationType.INTEGRITY_FAILED,
                    NotificationSeverity.ERROR,
                    "Integrity Check Failed: " + session.getJobName(),
                    detail
            );
        }
    }
}
