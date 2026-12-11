package com.restorexpro.backup;

import com.restorexpro.compression.ArchiveManager;
import com.restorexpro.database.BackupJobRepository;
import com.restorexpro.database.BackupSessionRepository;
import com.restorexpro.database.DatabaseManager;
import com.restorexpro.database.FileMetadataRepository;
import com.restorexpro.database.FileVersionRepository;
import com.restorexpro.encryption.EncryptionService;
import com.restorexpro.integrity.HashUtils;
import com.restorexpro.integrity.IntegrityChecker;
import com.restorexpro.integrity.IntegrityReport;
import com.restorexpro.integrity.IntegrityStatus;
import com.restorexpro.notifications.NotificationSeverity;
import com.restorexpro.notifications.NotificationService;
import com.restorexpro.notifications.NotificationType;
import com.restorexpro.storage.StorageDestinationService;
import com.restorexpro.utils.PatternMatcher;
import com.restorexpro.utils.WindowsPathUtils;
import com.restorexpro.versioning.FileVersion;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * Executes Full, Incremental, and Differential backups with streaming compression,
 * optional AES-256-GCM encryption, atomic finalization, and crash/interruption recovery.
 */
public class BackupEngine {

    private static final Logger LOG = LoggerFactory.getLogger(BackupEngine.class);
    private static final int IO_BUFFER = 64 * 1024;

    public record CandidateFile(
            Path sourceRoot,
            Path file,
            String relativePath,
            String entryPath,
            long size,
            long lastModifiedMs
    ) {
    }

    public record BackupPreview(
            List<CandidateFile> files,
            long totalBytes,
            long skippedCount,
            List<String> warnings
    ) {
    }

    private final DatabaseManager db;
    private final BackupJobRepository jobRepository;
    private final BackupSessionRepository sessionRepository;
    private final FileMetadataRepository fileMetadataRepository;
    private final FileVersionRepository fileVersionRepository;
    private final StorageDestinationService destinationService;
    private final ArchiveManager archiveManager;
    private final EncryptionService encryptionService;
    private final IntegrityChecker integrityChecker;
    private final NotificationService notificationService;
    private final Path tempDir;

    public BackupEngine(
            DatabaseManager db,
            BackupJobRepository jobRepository,
            BackupSessionRepository sessionRepository,
            FileMetadataRepository fileMetadataRepository,
            FileVersionRepository fileVersionRepository,
            StorageDestinationService destinationService,
            ArchiveManager archiveManager,
            EncryptionService encryptionService,
            IntegrityChecker integrityChecker,
            NotificationService notificationService,
            Path tempDir) {
        this.db = db;
        this.jobRepository = jobRepository;
        this.sessionRepository = sessionRepository;
        this.fileMetadataRepository = fileMetadataRepository;
        this.fileVersionRepository = fileVersionRepository;
        this.destinationService = destinationService;
        this.archiveManager = archiveManager;
        this.encryptionService = encryptionService;
        this.integrityChecker = integrityChecker;
        this.notificationService = notificationService;
        this.tempDir = tempDir;
    }

    /**
     * Marks any unfinished sessions from an interrupted run as INTERRUPTED and cleans orphaned temporary files.
     */
    public int recoverInterruptedSessions() {
        List<BackupSession> unfinished = sessionRepository.findUnfinishedSessions();
        for (BackupSession session : unfinished) {
            cleanupTemporaryArtifacts(session);
        }
        int count = sessionRepository.markUnfinishedAsInterrupted();
        if (count > 0) {
            LOG.warn("Recovered {} interrupted backup session(s) from previous run.", count);
            if (notificationService != null) {
                notificationService.notify(
                        NotificationType.BACKUP_FAILED,
                        NotificationSeverity.WARNING,
                        "Interrupted Backup(s) Recovered",
                        count + " unfinished backup session(s) were safely marked as INTERRUPTED and temporary files cleaned."
                );
            }
        }
        return count;
    }

    /**
     * Scans configured source directories and estimates file count and byte volume.
     */
    public BackupPreview previewFiles(BackupJob job) {
        List<CandidateFile> candidates = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        AtomicLong totalBytes = new AtomicLong();
        AtomicLong skipped = new AtomicLong();

        PatternMatcher matcher = new PatternMatcher(
                PatternMatcher.parsePatterns(job.getIncludePatterns()),
                PatternMatcher.parsePatterns(job.getExcludePatterns())
        );

        List<String> sources = job.getSourcePaths();
        boolean multiSource = sources.size() > 1;
        for (int i = 0; i < sources.size(); i++) {
            Path root = Path.of(sources.get(i)).toAbsolutePath().normalize();
            if (!Files.exists(root) || !Files.isDirectory(root)) {
                warnings.add("Source folder missing or inaccessible: " + root);
                continue;
            }
            String rootPrefix = multiSource
                    ? "src_" + i + "_" + WindowsPathUtils.sanitizeFileName(root.getFileName() == null ? "root" : root.getFileName().toString())
                    : "";

            try {
                Files.walkFileTree(WindowsPathUtils.toLongAwarePath(root), new SimpleFileVisitor<>() {
                    @Override
                    public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                        if (attrs.isSymbolicLink() || !attrs.isRegularFile()) {
                            return FileVisitResult.CONTINUE;
                        }
                        String rel = WindowsPathUtils.toUnixRelative(root, file);
                        if (!matcher.matches(Path.of(rel))) {
                            skipped.incrementAndGet();
                            return FileVisitResult.CONTINUE;
                        }
                        String entryPath = rootPrefix.isEmpty() ? rel : rootPrefix + "/" + rel;
                        long size = attrs.size();
                        long mtime = attrs.lastModifiedTime().toMillis();
                        candidates.add(new CandidateFile(root, file, rel, entryPath, size, mtime));
                        totalBytes.addAndGet(size);
                        return FileVisitResult.CONTINUE;
                    }

                    @Override
                    public FileVisitResult visitFileFailed(Path file, IOException exc) {
                        skipped.incrementAndGet();
                        warnings.add("Unreadable file skipped: " + file + " (" + exc.getMessage() + ")");
                        return FileVisitResult.CONTINUE;
                    }
                });
            } catch (IOException ex) {
                warnings.add("Error scanning source " + root + ": " + ex.getMessage());
            }
        }
        return new BackupPreview(candidates, totalBytes.get(), skipped.get(), warnings);
    }

    public BackupSession executeBackup(
            BackupJob job,
            BackupType overrideType,
            char[] encryptionPassword,
            BackupExecutionHandle handle,
            Consumer<BackupProgress> progressCallback) {

        BackupType effectiveType = overrideType != null ? overrideType : job.getBackupType();
        BackupExecutionHandle control = handle != null ? handle : new BackupExecutionHandle();

        BackupSession session = new BackupSession();
        session.setJobId(job.getId());
        session.setJobName(job.getName());
        session.setBackupType(effectiveType);
        session.setDestinationPath(job.getDestinationPath());
        session.setCompressed(job.isCompressionEnabled());
        session.setEncrypted(job.isEncryptionEnabled());
        session.setStatus(BackupSessionStatus.RUNNING);
        sessionRepository.save(session);

        long startMs = System.currentTimeMillis();
        Path destRoot = Path.of(job.getDestinationPath()).toAbsolutePath().normalize();
        Path jobFolder = destRoot.resolve(WindowsPathUtils.sanitizeFileName(job.getName()));
        Path tempArtifact = null;
        Path tempPlainZip = null;

        try {
            if (job.isEncryptionEnabled() && (encryptionPassword == null || encryptionPassword.length == 0)) {
                throw new IllegalArgumentException("Encryption is enabled for this job, but no password was provided.");
            }
            if (job.isEncryptionEnabled() && job.getEncryptionVerifier() != null && job.getEncryptionSalt() != null) {
                if (!encryptionService.verifyPassword(encryptionPassword, job.getEncryptionSalt(), job.getEncryptionVerifier())) {
                    throw new IllegalArgumentException("Provided password does not match the job's encryption password.");
                }
            }

            // 1. Scan sources
            emitProgress(progressCallback, session, "Scanning source files...", 0, 0, startMs);
            BackupPreview preview = previewFiles(job);
            if (preview.files().isEmpty() && preview.warnings().stream().anyMatch(w -> w.startsWith("Source folder missing"))) {
                throw new IllegalStateException("No accessible source folders found: " + String.join("; ", preview.warnings()));
            }

            // 2. Validate destination availability and free space
            StorageDestinationService.ValidationResult val = destinationService.validateDestination(
                    destRoot,
                    Math.max(1024L, preview.totalBytes() / 2),
                    job.getSourcePaths()
            );
            if (!val.valid()) {
                if (!val.available() && notificationService != null) {
                    notificationService.notify(
                            NotificationType.DESTINATION_UNAVAILABLE,
                            NotificationSeverity.ERROR,
                            "Backup Destination Unavailable",
                            job.getName() + ": " + val.message()
                    );
                } else if (notificationService != null) {
                    notificationService.notify(
                            NotificationType.INSUFFICIENT_STORAGE,
                            NotificationSeverity.ERROR,
                            "Destination Validation Failed",
                            job.getName() + ": " + val.message()
                    );
                }
                throw new IllegalStateException(val.message());
            }

            // 3. Resolve baseline for Incremental / Differential
            Map<String, BackedUpFileMetadata> baselineMap = Map.of();
            if (effectiveType == BackupType.INCREMENTAL) {
                Optional<BackupSession> latestCompleted = sessionRepository.findLatestCompleted(job.getId());
                if (latestCompleted.isPresent()) {
                    session.setBaseSessionId(latestCompleted.get().getId());
                    baselineMap = fileMetadataRepository.findCatalogSnapshotForJob(job.getId(), 0);
                } else {
                    LOG.info("No prior completed session for job {}; running FULL baseline instead of INCREMENTAL.", job.getName());
                    effectiveType = BackupType.FULL;
                    session.setBackupType(BackupType.FULL);
                }
            } else if (effectiveType == BackupType.DIFFERENTIAL) {
                Optional<BackupSession> latestFull = sessionRepository.findLatestCompletedFull(job.getId());
                if (latestFull.isPresent()) {
                    session.setBaseSessionId(latestFull.get().getId());
                    List<BackedUpFileMetadata> baseMeta = fileMetadataRepository.findBySessionId(latestFull.get().getId());
                    Map<String, BackedUpFileMetadata> fullMap = new LinkedHashMap<>();
                    for (BackedUpFileMetadata m : baseMeta) {
                        fullMap.put(m.getSourceRoot() + "|" + m.getRelativePath(), m);
                    }
                    baselineMap = fullMap;
                } else {
                    LOG.info("No prior FULL session for job {}; running FULL baseline instead of DIFFERENTIAL.", job.getName());
                    effectiveType = BackupType.FULL;
                    session.setBackupType(BackupType.FULL);
                }
            }

            // 4. Filter changed files and record deleted files (for incremental/differential)
            List<PlannedBackupFile> toBackup = new ArrayList<>();
            List<BackedUpFileMetadata> deletedRecords = new ArrayList<>();
            Map<String, CandidateFile> currentKeyMap = new LinkedHashMap<>();
            long skippedCount = preview.skippedCount();

            for (CandidateFile cf : preview.files()) {
                control.checkpoint();
                String key = cf.sourceRoot() + "|" + cf.relativePath();
                currentKeyMap.put(key, cf);

                if (effectiveType == BackupType.FULL) {
                    toBackup.add(new PlannedBackupFile(cf, FileChangeType.ADDED, null));
                } else {
                    BackedUpFileMetadata prev = baselineMap.get(key);
                    if (prev == null) {
                        toBackup.add(new PlannedBackupFile(cf, FileChangeType.ADDED, null));
                    } else if (prev.getFileSize() != cf.size() || prev.getLastModifiedMs() != cf.lastModifiedMs()) {
                        // Verify with SHA-256 so untouched files with touched timestamps aren't duplicated unnecessarily
                        String hash = HashUtils.sha256(cf.file());
                        if (!hash.equalsIgnoreCase(prev.getSha256Hash())) {
                            toBackup.add(new PlannedBackupFile(cf, FileChangeType.MODIFIED, hash));
                        } else {
                            skippedCount++;
                        }
                    } else {
                        skippedCount++;
                    }
                }
            }

            if (effectiveType != BackupType.FULL) {
                for (Map.Entry<String, BackedUpFileMetadata> entry : baselineMap.entrySet()) {
                    if (!currentKeyMap.containsKey(entry.getKey())) {
                        BackedUpFileMetadata prev = entry.getValue();
                        BackedUpFileMetadata del = new BackedUpFileMetadata();
                        del.setSessionId(session.getId());
                        del.setJobId(job.getId());
                        del.setSourceRoot(prev.getSourceRoot());
                        del.setRelativePath(prev.getRelativePath());
                        del.setFileName(prev.getFileName());
                        del.setFileExtension(prev.getFileExtension());
                        del.setFileSize(0);
                        del.setLastModifiedMs(0);
                        del.setSha256Hash("");
                        del.setEntryPath(prev.getEntryPath());
                        del.setChangeType(FileChangeType.DELETED);
                        deletedRecords.add(del);
                    }
                }
            }

            long plannedBytes = toBackup.stream().mapToLong(p -> p.candidate().size()).sum();
            session.setTotalFiles(toBackup.size());
            session.setTotalBytes(plannedBytes);
            session.setSkippedFiles(skippedCount);
            sessionRepository.save(session);

            Files.createDirectories(jobFolder);
            String stamp = "session_" + session.getId();

            List<BackedUpFileMetadata> metaRecords = new ArrayList<>(deletedRecords);
            AtomicLong processedBytes = new AtomicLong();
            AtomicLong processedFiles = new AtomicLong();

            if (job.isCompressionEnabled()) {
                Files.createDirectories(tempDir);
                Path finalArtifact = job.isEncryptionEnabled()
                        ? jobFolder.resolve(stamp + ".rxenc")
                        : jobFolder.resolve(stamp + ".zip");
                tempPlainZip = (job.isEncryptionEnabled() ? tempDir : jobFolder).resolve(stamp + ".zip.tmp");
                tempArtifact = job.isEncryptionEnabled() ? jobFolder.resolve(stamp + ".rxenc.tmp") : tempPlainZip;

                List<ArchiveManager.ArchiveInputItem> archiveItems = toBackup.stream()
                        .map(p -> new ArchiveManager.ArchiveInputItem(p.candidate().file(), p.candidate().entryPath()))
                        .toList();

                Map<String, ArchiveManager.ArchivedEntryDigest> digests = archiveManager.createZipArchive(
                        archiveItems,
                        tempPlainZip,
                        job.getCompressionLevel(),
                        (entryPath, deltaBytes, finished, sha) -> {
                            long bytesNow = processedBytes.addAndGet(deltaBytes);
                            long filesNow = finished ? processedFiles.incrementAndGet() : processedFiles.get();
                            session.setProcessedFiles(filesNow);
                            emitProgress(progressCallback, session, entryPath, bytesNow, filesNow, startMs);
                        },
                        () -> {
                            if (control.isPaused() && session.getStatus() != BackupSessionStatus.PAUSED) {
                                session.setStatus(BackupSessionStatus.PAUSED);
                                emitProgress(progressCallback, session, "Paused", processedBytes.get(), processedFiles.get(), startMs);
                            }
                            control.checkpoint();
                            if (!control.isPaused() && session.getStatus() == BackupSessionStatus.PAUSED) {
                                session.setStatus(BackupSessionStatus.RUNNING);
                            }
                        }
                );

                if (job.isEncryptionEnabled()) {
                    emitProgress(progressCallback, session, "Encrypting archive (AES-256-GCM)...", processedBytes.get(), processedFiles.get(), startMs);
                    control.checkpoint();
                    EncryptionService.EncryptionMetadata encMeta = encryptionService.encryptFile(
                            tempPlainZip, tempArtifact, encryptionPassword);
                    session.setEncryptionSalt(encMeta.saltBase64());
                    session.setEncryptionNonce(encMeta.nonceBase64());
                    Files.deleteIfExists(tempPlainZip);
                }

                Files.move(tempArtifact, finalArtifact, StandardCopyOption.REPLACE_EXISTING);
                session.setArtifactPath(finalArtifact.toString());
                session.setStoredBytes(Files.size(finalArtifact));

                for (PlannedBackupFile p : toBackup) {
                    ArchiveManager.ArchivedEntryDigest d = digests.get(p.candidate().entryPath());
                    String hash = d != null ? d.sha256Hash() : HashUtils.sha256(p.candidate().file());
                    metaRecords.add(buildMetadata(session, job, p.candidate(), p.changeType(), hash));
                }
            } else {
                // Uncompressed directory mode
                Path finalDir = jobFolder.resolve(stamp + "_files");
                tempArtifact = jobFolder.resolve(stamp + "_files_tmp");
                Files.createDirectories(tempArtifact);
                long storedTotal = 0;

                for (PlannedBackupFile p : toBackup) {
                    control.checkpoint();
                    CandidateFile cf = p.candidate();
                    Path outTarget = WindowsPathUtils.resolveSafely(tempArtifact, cf.entryPath());
                    Files.createDirectories(outTarget.getParent());

                    String sha256;
                    if (job.isEncryptionEnabled()) {
                        sha256 = p.precomputedHash() != null ? p.precomputedHash() : HashUtils.sha256(cf.file());
                        Path encTarget = Path.of(outTarget + ".rxenc");
                        encryptionService.encryptFile(cf.file(), encTarget, encryptionPassword);
                        storedTotal += Files.size(encTarget);
                        long b = processedBytes.addAndGet(cf.size());
                        long f = processedFiles.incrementAndGet();
                        emitProgress(progressCallback, session, cf.relativePath(), b, f, startMs);
                    } else {
                        sha256 = copyFileStreamingAndHash(cf.file(), outTarget, control, delta -> {
                            long b = processedBytes.addAndGet(delta);
                            emitProgress(progressCallback, session, cf.relativePath(), b, processedFiles.get(), startMs);
                        });
                        storedTotal += Files.size(outTarget);
                        long f = processedFiles.incrementAndGet();
                        emitProgress(progressCallback, session, cf.relativePath(), processedBytes.get(), f, startMs);
                    }
                    metaRecords.add(buildMetadata(session, job, cf, p.changeType(), sha256));
                }

                Files.move(tempArtifact, finalDir, StandardCopyOption.REPLACE_EXISTING);
                session.setArtifactPath(finalDir.toString());
                session.setStoredBytes(storedTotal);
            }

            // Compute manifest SHA-256 across all cataloged entries
            StringBuilder manifest = new StringBuilder();
            for (BackedUpFileMetadata m : metaRecords) {
                manifest.append(m.getEntryPath()).append('|').append(m.getChangeType()).append('|')
                        .append(m.getFileSize()).append('|').append(m.getSha256Hash()).append('\n');
            }
            session.setManifestHash(HashUtils.sha256String(manifest.toString()));
            session.setProcessedFiles(processedFiles.get());
            session.setStatus(BackupSessionStatus.COMPLETED);
            session.setCompletedAt(System.currentTimeMillis());

            // Persist session, file metadata, and file versions atomically in a single SQLite transaction
            db.runInTransaction(conn -> {
                sessionRepository.save(conn, session);
                fileMetadataRepository.saveBatch(conn, metaRecords);

                List<FileVersion> versions = new ArrayList<>();
                for (BackedUpFileMetadata m : metaRecords) {
                    if (m.getChangeType() == FileChangeType.DELETED) {
                        continue;
                    }
                    int nextVer = fileVersionRepository.nextVersionNumber(conn, job.getId(), m.getSourceRoot(), m.getRelativePath());
                    FileVersion v = new FileVersion();
                    v.setJobId(job.getId());
                    v.setSessionId(session.getId());
                    v.setSourceRoot(m.getSourceRoot());
                    v.setRelativePath(m.getRelativePath());
                    v.setVersionNumber(nextVer);
                    v.setFileSize(m.getFileSize());
                    v.setLastModifiedMs(m.getLastModifiedMs());
                    v.setSha256Hash(m.getSha256Hash());
                    v.setEntryPath(m.getEntryPath());
                    versions.add(v);
                }
                fileVersionRepository.saveBatch(conn, versions);
            });

            job.setLastRunAt(session.getCompletedAt());
            job.setLastStatus(BackupSessionStatus.COMPLETED.name());
            jobRepository.save(job);

            // Optional post-backup integrity verification
            if (job.isVerifyAfterBackup() && integrityChecker != null) {
                emitProgress(progressCallback, session, "Verifying backup integrity...", processedBytes.get(), processedFiles.get(), startMs);
                IntegrityReport report = integrityChecker.verifySession(session, encryptionPassword);
                if (report.getStatus() == IntegrityStatus.VERIFIED) {
                    session.setVerified(true);
                    session.setLastVerifiedAt(report.getCheckedAt());
                }
            }

            emitProgress(progressCallback, session, "Backup completed successfully", processedBytes.get(), processedFiles.get(), startMs);
            if (notificationService != null) {
                notificationService.notify(
                        NotificationType.BACKUP_COMPLETED,
                        NotificationSeverity.SUCCESS,
                        "Backup Completed: " + job.getName(),
                        String.format("%s finished: %d file(s) backed up (%d skipped).",
                                effectiveType.getDisplayName(), session.getProcessedFiles(), session.getSkippedFiles())
                );
            }
            return session;

        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            cleanupPathQuietly(tempPlainZip);
            cleanupPathQuietly(tempArtifact);
            session.setStatus(BackupSessionStatus.CANCELLED);
            session.setCompletedAt(System.currentTimeMillis());
            session.setErrorMessage("Cancelled by user.");
            sessionRepository.save(session);
            job.setLastRunAt(session.getCompletedAt());
            job.setLastStatus(BackupSessionStatus.CANCELLED.name());
            jobRepository.save(job);
            emitProgress(progressCallback, session, "Backup cancelled", 0, session.getProcessedFiles(), startMs);
            return session;
        } catch (Exception ex) {
            LOG.error("Backup failed for job {}", job.getName(), ex);
            cleanupPathQuietly(tempPlainZip);
            cleanupPathQuietly(tempArtifact);
            session.setStatus(BackupSessionStatus.FAILED);
            session.setCompletedAt(System.currentTimeMillis());
            session.setErrorMessage(ex.getMessage());
            session.setFailedFiles(Math.max(1, session.getFailedFiles()));
            sessionRepository.save(session);
            job.setLastRunAt(session.getCompletedAt());
            job.setLastStatus(BackupSessionStatus.FAILED.name());
            jobRepository.save(job);
            if (notificationService != null) {
                notificationService.notify(
                        NotificationType.BACKUP_FAILED,
                        NotificationSeverity.ERROR,
                        "Backup Failed: " + job.getName(),
                        ex.getMessage() == null ? "Unknown backup failure" : ex.getMessage()
                );
            }
            emitProgress(progressCallback, session, "Failed: " + ex.getMessage(), 0, session.getProcessedFiles(), startMs);
            return session;
        }
    }

    private String copyFileStreamingAndHash(Path source, Path target, BackupExecutionHandle control, Consumer<Long> bytesDelta)
            throws IOException, InterruptedException {
        MessageDigest md = HashUtils.newSha256();
        byte[] buf = new byte[IO_BUFFER];
        try (InputStream in = new BufferedInputStream(Files.newInputStream(WindowsPathUtils.toLongAwarePath(source)));
             OutputStream out = new BufferedOutputStream(Files.newOutputStream(WindowsPathUtils.toLongAwarePath(target)))) {
            int read;
            while ((read = in.read(buf)) != -1) {
                control.checkpoint();
                out.write(buf, 0, read);
                md.update(buf, 0, read);
                bytesDelta.accept((long) read);
            }
        }
        return HexFormat.of().formatHex(md.digest());
    }

    private BackedUpFileMetadata buildMetadata(BackupSession session, BackupJob job, CandidateFile cf,
                                               FileChangeType changeType, String sha256) {
        BackedUpFileMetadata m = new BackedUpFileMetadata();
        m.setSessionId(session.getId());
        m.setJobId(job.getId());
        m.setSourceRoot(cf.sourceRoot().toString());
        m.setRelativePath(cf.relativePath());
        String name = cf.file().getFileName().toString();
        m.setFileName(name);
        int dot = name.lastIndexOf('.');
        m.setFileExtension(dot >= 0 && dot < name.length() - 1 ? name.substring(dot + 1) : "");
        m.setFileSize(cf.size());
        m.setLastModifiedMs(cf.lastModifiedMs());
        m.setSha256Hash(sha256);
        m.setEntryPath(cf.entryPath());
        m.setChangeType(changeType);
        return m;
    }

    private void emitProgress(Consumer<BackupProgress> cb, BackupSession s, String currentFile,
                              long processedBytes, long processedFiles, long startMs) {
        if (cb == null) {
            return;
        }
        long elapsedMs = Math.max(1L, System.currentTimeMillis() - startMs);
        double bps = (processedBytes * 1000.0) / elapsedMs;
        cb.accept(new BackupProgress(
                s.getId(),
                s.getJobName(),
                s.getStatus(),
                currentFile,
                processedFiles,
                s.getTotalFiles(),
                s.getSkippedFiles(),
                s.getFailedFiles(),
                processedBytes,
                s.getTotalBytes(),
                bps,
                currentFile
        ));
    }

    private void cleanupTemporaryArtifacts(BackupSession session) {
        if (session.getDestinationPath() == null || session.getJobName() == null) {
            return;
        }
        Path jobFolder = Path.of(session.getDestinationPath()).resolve(WindowsPathUtils.sanitizeFileName(session.getJobName()));
        String stamp = "session_" + session.getId();
        cleanupPathQuietly(jobFolder.resolve(stamp + ".zip.tmp"));
        cleanupPathQuietly(jobFolder.resolve(stamp + ".rxenc.tmp"));
        cleanupPathQuietly(jobFolder.resolve(stamp + "_files_tmp"));
        if (tempDir != null) {
            cleanupPathQuietly(tempDir.resolve(stamp + ".zip.tmp"));
        }
    }

    private void cleanupPathQuietly(Path path) {
        if (path == null || !Files.exists(path)) {
            return;
        }
        try {
            if (Files.isDirectory(path)) {
                try (Stream<Path> walk = Files.walk(path)) {
                    walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                        try {
                            Files.deleteIfExists(p);
                        } catch (IOException ignored) {
                        }
                    });
                }
            } else {
                Files.deleteIfExists(path);
            }
        } catch (IOException ignored) {
        }
    }

    private record PlannedBackupFile(CandidateFile candidate, FileChangeType changeType, String precomputedHash) {
    }
}
