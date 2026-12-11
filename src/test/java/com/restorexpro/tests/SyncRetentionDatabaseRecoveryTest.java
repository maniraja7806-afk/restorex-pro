package com.restorexpro.tests;

import com.restorexpro.app.AppContext;
import com.restorexpro.backup.BackupJob;
import com.restorexpro.backup.BackupSession;
import com.restorexpro.backup.BackupSessionStatus;
import com.restorexpro.backup.BackupType;
import com.restorexpro.retention.RetentionPolicy;
import com.restorexpro.retention.RetentionService;
import com.restorexpro.sync.ConflictStrategy;
import com.restorexpro.sync.SyncAction;
import com.restorexpro.sync.SyncMode;
import com.restorexpro.sync.SyncPlan;
import com.restorexpro.sync.SyncReport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SyncRetentionDatabaseRecoveryTest {

    @TempDir
    Path tempRoot;

    @Test
    void testTwoWaySyncConflictDetectionAndSafeResolution() throws Exception {
        Path dbPath = tempRoot.resolve("sync.db");
        Path dirA = tempRoot.resolve("folderA");
        Path dirB = tempRoot.resolve("folderB");
        Files.createDirectories(dirA);
        Files.createDirectories(dirB);

        Files.writeString(dirA.resolve("onlyA.txt"), "From A");
        Files.writeString(dirB.resolve("onlyB.txt"), "From B");
        Files.writeString(dirA.resolve("shared.txt"), "Version A");
        Files.writeString(dirB.resolve("shared.txt"), "Version B");

        try (AppContext ctx = new AppContext(dbPath)) {
            SyncPlan plan = ctx.getSyncEngine().buildPlan("TwoWayTest", dirA, dirB, SyncMode.TWO_WAY, null);
            assertEquals(1, plan.countByAction(SyncAction.COPY_TO_TARGET));
            assertEquals(1, plan.countByAction(SyncAction.COPY_TO_SOURCE));
            assertEquals(1, plan.countByAction(SyncAction.CONFLICT));

            // Safe default SKIP_CONFLICTS never deletes or overwrites conflicting files
            SyncReport report = ctx.getSyncEngine().executePlan(plan, ConflictStrategy.SKIP_CONFLICTS);
            assertEquals("COMPLETED_WITH_CONFLICTS", report.getStatus());
            assertEquals(1, report.getConflictsDetected());
            assertEquals(1, report.getConflictsUnresolved());
            assertEquals("From A", Files.readString(dirB.resolve("onlyA.txt")));
            assertEquals("From B", Files.readString(dirA.resolve("onlyB.txt")));
            assertEquals("Version A", Files.readString(dirA.resolve("shared.txt")));
            assertEquals("Version B", Files.readString(dirB.resolve("shared.txt")));
        }
    }

    @Test
    void testRetentionCleanupProtectsVerifiedAndNeverDeletesSource() throws Exception {
        Path dbPath = tempRoot.resolve("ret.db");
        Path srcDir = tempRoot.resolve("srcRet");
        Path dstDir = tempRoot.resolve("dstRet");
        Files.createDirectories(srcDir);
        Files.createDirectories(dstDir);
        Path userFile = srcDir.resolve("important.txt");
        Files.writeString(userFile, "Keep this source file forever");

        try (AppContext ctx = new AppContext(dbPath)) {
            BackupJob job = new BackupJob();
            job.setName("RetentionJob");
            job.setSourcePaths(List.of(srcDir.toString()));
            job.setDestinationPath(dstDir.toString());
            job.setVerifyAfterBackup(false);
            ctx.getJobRepository().save(job);

            long dayMs = 86_400_000L;
            long now = System.currentTimeMillis();
            for (int i = 0; i < 4; i++) {
                BackupSession s = ctx.getBackupEngine().executeBackup(job, BackupType.FULL, null, null, null);
                // Backdate older sessions so they fall outside daily/weekly/monthly retention windows
                s.setStartedAt(now - (400L - i) * dayMs);
                if (i == 0) {
                    s.setVerified(true); // oldest is verified -> must stay protected!
                }
                ctx.getSessionRepository().save(s);
            }

            RetentionPolicy policy = new RetentionPolicy(1, 0, 0, 0, true);
            RetentionService.RetentionCleanupPreview preview = ctx.getRetentionService().previewCleanup(job, policy, now);
            // Kept: latest 1 + oldest verified 1 = 2; Deletable = 2
            assertEquals(2, preview.keptSessions().size());
            assertEquals(2, preview.deletableSessions().size());

            int removed = ctx.getRetentionService().executeCleanup(preview);
            assertEquals(2, removed);
            assertTrue(Files.exists(userFile), "Source user file must never be deleted by retention cleanup");
        }
    }

    @Test
    void testDatabaseIntegrityAndInterruptedSessionRecovery() throws Exception {
        Path dbPath = tempRoot.resolve("recovery.db");
        Path dstDir = tempRoot.resolve("dstRec");
        Files.createDirectories(dstDir);

        try (AppContext ctx = new AppContext(dbPath)) {
            assertTrue(ctx.getDatabaseManager().checkIntegrity());

            BackupJob job = new BackupJob();
            job.setName("CrashJob");
            job.setSourcePaths(List.of(tempRoot.toString()));
            job.setDestinationPath(dstDir.toString());
            ctx.getJobRepository().save(job);

            BackupSession interrupted = new BackupSession();
            interrupted.setJobId(job.getId());
            interrupted.setJobName(job.getName());
            interrupted.setBackupType(BackupType.FULL);
            interrupted.setStatus(BackupSessionStatus.RUNNING);
            interrupted.setDestinationPath(dstDir.toString());
            ctx.getSessionRepository().save(interrupted);

            Path orphanTmp = dstDir.resolve("CrashJob").resolve("session_" + interrupted.getId() + ".zip.tmp");
            Files.createDirectories(orphanTmp.getParent());
            Files.writeString(orphanTmp, "partial bytes");

            int recovered = ctx.getBackupEngine().recoverInterruptedSessions();
            assertEquals(1, recovered);
            assertFalse(Files.exists(orphanTmp));

            BackupSession reloaded = ctx.getSessionRepository().findById(interrupted.getId()).orElseThrow();
            assertEquals(BackupSessionStatus.INTERRUPTED, reloaded.getStatus());
        }
    }
}
