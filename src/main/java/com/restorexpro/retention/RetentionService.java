package com.restorexpro.retention;

import com.restorexpro.backup.BackupJob;
import com.restorexpro.backup.BackupSession;
import com.restorexpro.backup.BackupSessionStatus;
import com.restorexpro.database.BackupSessionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.WeekFields;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Evaluates backup retention policies, protects the latest verified backup and active chain bases,
 * provides a cleanup preview, and deletes only backup artifacts (never source files).
 */
public class RetentionService {

    private static final Logger LOG = LoggerFactory.getLogger(RetentionService.class);

    public record CleanupCandidate(BackupSession session, String reason, long reclaimableBytes) {
    }

    public record RetentionCleanupPreview(
            List<BackupSession> keptSessions,
            List<CleanupCandidate> deletableSessions,
            long estimatedReclaimBytes
    ) {
    }

    private final BackupSessionRepository sessionRepository;

    public RetentionService(BackupSessionRepository sessionRepository) {
        this.sessionRepository = sessionRepository;
    }

    public RetentionCleanupPreview previewCleanup(BackupJob job, RetentionPolicy policy, long nowMillis) {
        List<BackupSession> completed = sessionRepository.findByJobId(job.getId()).stream()
                .filter(s -> s.getStatus() == BackupSessionStatus.COMPLETED)
                .sorted(Comparator.comparingLong(BackupSession::getStartedAt).reversed())
                .toList();

        if (completed.isEmpty()) {
            return new RetentionCleanupPreview(List.of(), List.of(), 0L);
        }

        RetentionPolicy effective = policy != null ? policy : new RetentionPolicy();
        Set<String> keepIds = new HashSet<>();
        Map<String, BackupSession> byId = new HashMap<>();
        for (BackupSession s : completed) {
            byId.put(s.getId(), s);
        }

        // 1. Keep latest N backups
        for (int i = 0; i < Math.min(effective.getKeepLatestN(), completed.size()); i++) {
            keepIds.add(completed.get(i).getId());
        }

        // 2. Protect latest verified backup
        if (effective.isProtectLatestVerified()) {
            completed.stream()
                    .filter(BackupSession::isVerified)
                    .findFirst()
                    .ifPresent(s -> keepIds.add(s.getId()));
        }

        // 3. Daily / Weekly / Monthly GFS buckets
        ZoneId zone = ZoneId.systemDefault();
        long dayMs = 86_400_000L;
        Set<String> dailyBuckets = new HashSet<>();
        Set<String> weeklyBuckets = new HashSet<>();
        Set<String> monthlyBuckets = new HashSet<>();

        for (BackupSession s : completed) {
            long ageMs = Math.max(0L, nowMillis - s.getStartedAt());
            LocalDate date = Instant.ofEpochMilli(s.getStartedAt()).atZone(zone).toLocalDate();

            if (effective.getKeepDailyForDays() > 0 && ageMs <= effective.getKeepDailyForDays() * dayMs) {
                if (dailyBuckets.add(date.toString())) {
                    keepIds.add(s.getId());
                }
            }
            if (effective.getKeepWeeklyForDays() > 0 && ageMs <= effective.getKeepWeeklyForDays() * dayMs) {
                int week = date.get(WeekFields.of(Locale.getDefault()).weekOfWeekBasedYear());
                int weekYear = date.get(WeekFields.of(Locale.getDefault()).weekBasedYear());
                if (weeklyBuckets.add(weekYear + "-W" + week)) {
                    keepIds.add(s.getId());
                }
            }
            if (effective.getKeepMonthlyForDays() > 0 && ageMs <= effective.getKeepMonthlyForDays() * dayMs) {
                if (monthlyBuckets.add(date.getYear() + "-" + date.getMonthValue())) {
                    keepIds.add(s.getId());
                }
            }
        }

        // 4. Preserve dependency chain bases for all kept incremental/differential sessions
        boolean changed = true;
        while (changed) {
            changed = false;
            for (String id : new ArrayList<>(keepIds)) {
                BackupSession s = byId.get(id);
                if (s != null && s.getBaseSessionId() != null && byId.containsKey(s.getBaseSessionId())) {
                    if (keepIds.add(s.getBaseSessionId())) {
                        changed = true;
                    }
                }
            }
        }

        List<BackupSession> kept = new ArrayList<>();
        List<CleanupCandidate> deletable = new ArrayList<>();
        long reclaimBytes = 0;

        for (BackupSession s : completed) {
            if (keepIds.contains(s.getId())) {
                kept.add(s);
            } else {
                long bytes = s.getStoredBytes();
                reclaimBytes += bytes;
                deletable.add(new CleanupCandidate(s, "Outside retention policy window", bytes));
            }
        }

        return new RetentionCleanupPreview(kept, deletable, reclaimBytes);
    }

    /**
     * Deletes only backup artifacts and session catalog rows for the previewed cleanup candidates.
     * Source user directories are never touched.
     */
    public int executeCleanup(RetentionCleanupPreview preview) {
        int deletedCount = 0;
        for (CleanupCandidate candidate : preview.deletableSessions()) {
            BackupSession s = candidate.session();
            deleteArtifactQuietly(s.getArtifactPath());
            sessionRepository.delete(s.getId());
            deletedCount++;
            LOG.info("Retention cleanup removed backup session {} (artifact={})", s.getId(), s.getArtifactPath());
        }
        return deletedCount;
    }

    private void deleteArtifactQuietly(String artifactPath) {
        if (artifactPath == null || artifactPath.isBlank()) {
            return;
        }
        Path p = Path.of(artifactPath);
        if (!Files.exists(p)) {
            return;
        }
        try {
            if (Files.isDirectory(p)) {
                try (Stream<Path> walk = Files.walk(p)) {
                    walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                        try {
                            Files.deleteIfExists(path);
                        } catch (IOException ignored) {
                        }
                    });
                }
            } else {
                Files.deleteIfExists(p);
            }
        } catch (IOException ex) {
            LOG.warn("Failed deleting backup artifact {}: {}", artifactPath, ex.getMessage());
        }
    }
}
