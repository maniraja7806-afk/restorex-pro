package com.restorexpro.sync;

import com.restorexpro.database.SyncHistoryRepository;
import com.restorexpro.integrity.HashUtils;
import com.restorexpro.notifications.NotificationSeverity;
import com.restorexpro.notifications.NotificationService;
import com.restorexpro.notifications.NotificationType;
import com.restorexpro.utils.PatternMatcher;
import com.restorexpro.utils.WindowsPathUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Folder synchronization engine supporting One-Way, Two-Way, Mirror, and Preview-Only modes.
 * Uses timestamps and SHA-256 hashes; never silently deletes files during conflicts.
 */
public class SyncEngine {

    private static final Logger LOG = LoggerFactory.getLogger(SyncEngine.class);

    private record FileEntry(Path path, long size, long modifiedMs) {
    }

    private final SyncHistoryRepository syncHistoryRepository;
    private final NotificationService notificationService;

    public SyncEngine(SyncHistoryRepository syncHistoryRepository, NotificationService notificationService) {
        this.syncHistoryRepository = syncHistoryRepository;
        this.notificationService = notificationService;
    }

    public SyncPlan buildPlan(String name, Path sourceDir, Path targetDir, SyncMode mode, String excludePatterns) throws IOException {
        Path src = sourceDir.toAbsolutePath().normalize();
        Path dst = targetDir.toAbsolutePath().normalize();
        if (!Files.exists(src) || !Files.isDirectory(src)) {
            throw new IOException("Source folder does not exist: " + src);
        }
        if (src.equals(dst)) {
            throw new IOException("Source and destination folders must be different.");
        }

        PatternMatcher matcher = new PatternMatcher(null, PatternMatcher.parsePatterns(excludePatterns));
        Map<String, FileEntry> sourceFiles = scanDirectory(src, matcher);
        Map<String, FileEntry> targetFiles = Files.exists(dst) ? scanDirectory(dst, matcher) : Map.of();

        Set<String> allKeys = new TreeSet<>();
        allKeys.addAll(sourceFiles.keySet());
        allKeys.addAll(targetFiles.keySet());

        SyncPlan plan = new SyncPlan();
        plan.setName(name == null || name.isBlank() ? src.getFileName() + " <-> " + dst.getFileName() : name);
        plan.setSourcePath(src.toString());
        plan.setTargetPath(dst.toString());
        plan.setMode(mode);
        plan.setExcludePatterns(excludePatterns);

        for (String rel : allKeys) {
            FileEntry s = sourceFiles.get(rel);
            FileEntry t = targetFiles.get(rel);
            SyncItem item = new SyncItem();
            item.setRelativePath(rel);

            if (s != null) {
                item.setSourceSize(s.size());
                item.setSourceModifiedMs(s.modifiedMs());
            }
            if (t != null) {
                item.setTargetSize(t.size());
                item.setTargetModifiedMs(t.modifiedMs());
            }

            if (s != null && t == null) {
                item.setProposedAction(SyncAction.COPY_TO_TARGET);
                item.setReason("New file in source");
            } else if (s == null && t != null) {
                switch (mode) {
                    case MIRROR -> {
                        item.setProposedAction(SyncAction.DELETE_TARGET);
                        item.setReason("Extra file in target (Mirror deletion)");
                    }
                    case TWO_WAY -> {
                        item.setProposedAction(SyncAction.COPY_TO_SOURCE);
                        item.setReason("New file in target");
                    }
                    case ONE_WAY, PREVIEW_ONLY -> {
                        item.setProposedAction(SyncAction.UNCHANGED);
                        item.setReason("Exists only in target (preserved in " + mode.name() + ")");
                    }
                }
            } else if (s != null && t != null) {
                String sHash = HashUtils.sha256(s.path());
                String tHash = HashUtils.sha256(t.path());
                item.setSourceHash(sHash);
                item.setTargetHash(tHash);

                if (sHash.equalsIgnoreCase(tHash)) {
                    item.setProposedAction(SyncAction.UNCHANGED);
                    item.setReason("Identical SHA-256 content");
                } else if (mode == SyncMode.TWO_WAY) {
                    // Both exist and differ in content -> explicit conflict for safe resolution!
                    item.setProposedAction(SyncAction.CONFLICT);
                    item.setReason("Modified differently on both sides (Source: "
                            + s.modifiedMs() + ", Target: " + t.modifiedMs() + ")");
                } else {
                    item.setProposedAction(SyncAction.UPDATE_TARGET);
                    item.setReason("Content differs from source (SHA-256 mismatch)");
                }
            }

            plan.getItems().add(item);
        }

        return plan;
    }

    public SyncReport executePlan(SyncPlan plan, ConflictStrategy defaultConflictStrategy) {
        SyncReport report = new SyncReport();
        report.setName(plan.getName());
        report.setSourcePath(plan.getSourcePath());
        report.setTargetPath(plan.getTargetPath());
        report.setMode(plan.getMode());
        report.setExcludePatterns(plan.getExcludePatterns());
        report.setStartedAt(System.currentTimeMillis());

        if (plan.getMode() == SyncMode.PREVIEW_ONLY) {
            report.setStatus("PREVIEW_ONLY");
            report.setCompletedAt(System.currentTimeMillis());
            report.getDetails().add("Preview mode: no files were modified.");
            return report;
        }

        Path srcRoot = Path.of(plan.getSourcePath());
        Path dstRoot = Path.of(plan.getTargetPath());
        ConflictStrategy fallback = defaultConflictStrategy == null ? ConflictStrategy.SKIP_CONFLICTS : defaultConflictStrategy;

        try {
            Files.createDirectories(dstRoot);
            for (SyncItem item : plan.getItems()) {
                SyncAction action = item.getProposedAction();
                if (action == SyncAction.UNCHANGED) {
                    continue;
                }
                Path srcFile = WindowsPathUtils.toLongAwarePath(WindowsPathUtils.resolveSafely(srcRoot, item.getRelativePath()));
                Path dstFile = WindowsPathUtils.toLongAwarePath(WindowsPathUtils.resolveSafely(dstRoot, item.getRelativePath()));

                if (action == SyncAction.CONFLICT) {
                    report.setConflictsDetected(report.getConflictsDetected() + 1);
                    ConflictStrategy strategy = item.getResolvedStrategy() != null ? item.getResolvedStrategy() : fallback;
                    switch (strategy) {
                        case SKIP_CONFLICTS -> {
                            report.setConflictsUnresolved(report.getConflictsUnresolved() + 1);
                            report.getDetails().add("CONFLICT SKIPPED: " + item.getRelativePath());
                        }
                        case PREFER_SOURCE -> {
                            copyPreservingParent(srcFile, dstFile);
                            report.setFilesUpdated(report.getFilesUpdated() + 1);
                            report.getDetails().add("CONFLICT RESOLVED (Source -> Target): " + item.getRelativePath());
                        }
                        case PREFER_TARGET -> {
                            copyPreservingParent(dstFile, srcFile);
                            report.setFilesUpdated(report.getFilesUpdated() + 1);
                            report.getDetails().add("CONFLICT RESOLVED (Target -> Source): " + item.getRelativePath());
                        }
                        case KEEP_NEWER -> {
                            if (item.getSourceModifiedMs() >= item.getTargetModifiedMs()) {
                                copyPreservingParent(srcFile, dstFile);
                            } else {
                                copyPreservingParent(dstFile, srcFile);
                            }
                            report.setFilesUpdated(report.getFilesUpdated() + 1);
                            report.getDetails().add("CONFLICT RESOLVED (Newer Kept): " + item.getRelativePath());
                        }
                        case KEEP_BOTH_RENAME -> {
                            Path renamedTargetCopy = generateConflictCopyPath(dstFile);
                            copyPreservingParent(dstFile, renamedTargetCopy);
                            copyPreservingParent(srcFile, dstFile);
                            Path renamedSourceCopy = generateConflictCopyPath(srcFile);
                            copyPreservingParent(renamedTargetCopy, renamedSourceCopy);
                            report.setFilesCopied(report.getFilesCopied() + 2);
                            report.getDetails().add("CONFLICT KEPT BOTH: " + item.getRelativePath());
                        }
                    }
                    continue;
                }

                switch (action) {
                    case COPY_TO_TARGET -> {
                        copyPreservingParent(srcFile, dstFile);
                        report.setFilesCopied(report.getFilesCopied() + 1);
                    }
                    case UPDATE_TARGET -> {
                        copyPreservingParent(srcFile, dstFile);
                        report.setFilesUpdated(report.getFilesUpdated() + 1);
                    }
                    case COPY_TO_SOURCE, UPDATE_SOURCE -> {
                        copyPreservingParent(dstFile, srcFile);
                        report.setFilesCopied(report.getFilesCopied() + 1);
                    }
                    case DELETE_TARGET -> {
                        Files.deleteIfExists(dstFile);
                        report.setFilesDeleted(report.getFilesDeleted() + 1);
                    }
                    default -> {
                    }
                }
            }
            report.setStatus(report.getConflictsUnresolved() > 0 ? "COMPLETED_WITH_CONFLICTS" : "COMPLETED");
        } catch (Exception ex) {
            LOG.error("Synchronization failed", ex);
            report.setStatus("FAILED");
            report.getDetails().add("ERROR: " + ex.getMessage());
        } finally {
            report.setCompletedAt(System.currentTimeMillis());
            syncHistoryRepository.save(report);
            if (report.getConflictsDetected() > 0 && notificationService != null) {
                notificationService.notify(
                        NotificationType.SYNC_CONFLICT,
                        report.getConflictsUnresolved() > 0 ? NotificationSeverity.WARNING : NotificationSeverity.INFO,
                        "Sync Conflicts Detected: " + plan.getName(),
                        String.format("Detected %d conflict(s), %d unresolved.",
                                report.getConflictsDetected(), report.getConflictsUnresolved())
                );
            }
        }
        return report;
    }

    private void copyPreservingParent(Path from, Path to) throws IOException {
        Path parent = to.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.copy(from, to, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
    }

    private Path generateConflictCopyPath(Path original) {
        String name = original.getFileName().toString();
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : "";
        Path parent = original.getParent();
        int i = 1;
        Path candidate;
        do {
            String copyName = base + " (sync conflict " + i + ")" + ext;
            candidate = parent != null ? parent.resolve(copyName) : Path.of(copyName);
            i++;
        } while (Files.exists(candidate));
        return candidate;
    }

    private Map<String, FileEntry> scanDirectory(Path root, PatternMatcher matcher) throws IOException {
        Map<String, FileEntry> map = new LinkedHashMap<>();
        Files.walkFileTree(WindowsPathUtils.toLongAwarePath(root), new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                if (attrs.isSymbolicLink() || !attrs.isRegularFile()) {
                    return FileVisitResult.CONTINUE;
                }
                String rel = WindowsPathUtils.toUnixRelative(root, file);
                if (matcher.matches(Path.of(rel))) {
                    map.put(rel, new FileEntry(file, attrs.size(), attrs.lastModifiedTime().toMillis()));
                }
                return FileVisitResult.CONTINUE;
            }
        });
        return map;
    }
}
