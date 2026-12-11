package com.restorexpro.tests;

import com.restorexpro.app.AppContext;
import com.restorexpro.backup.BackedUpFileMetadata;
import com.restorexpro.backup.BackupExecutionHandle;
import com.restorexpro.backup.BackupJob;
import com.restorexpro.backup.BackupSession;
import com.restorexpro.backup.BackupSessionStatus;
import com.restorexpro.backup.BackupType;
import com.restorexpro.restore.ConflictResolution;
import com.restorexpro.restore.RestoreReport;
import com.restorexpro.versioning.FileVersion;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BackupAndRestoreTest {

    @TempDir
    Path tempRoot;

    @Test
    void testFullIncrementalDifferentialBackupAndRestoreWorkflow() throws Exception {
        Path dbPath = tempRoot.resolve("catalog.db");
        Path sourceDir = tempRoot.resolve("source");
        Path destDir = tempRoot.resolve("backups");
        Path restoreDir = tempRoot.resolve("restored");
        Files.createDirectories(sourceDir.resolve("docs"));
        Files.createDirectories(destDir);

        Files.writeString(sourceDir.resolve("alpha.txt"), "Alpha v1");
        Files.writeString(sourceDir.resolve("docs/report.txt"), "Report v1");
        Files.writeString(sourceDir.resolve("ignore.tmp"), "Should be excluded");

        try (AppContext ctx = new AppContext(dbPath)) {
            BackupJob job = new BackupJob();
            job.setName("PortfolioSuite");
            job.setSourcePaths(List.of(sourceDir.toString()));
            job.setDestinationPath(destDir.toString());
            job.setBackupType(BackupType.FULL);
            job.setExcludePatterns("*.tmp");
            job.setCompressionEnabled(true);
            job.setCompressionLevel(6);
            job.setVerifyAfterBackup(true);
            ctx.getJobRepository().save(job);

            // 1. Full Backup
            BackupSession full = ctx.getBackupEngine().executeBackup(job, BackupType.FULL, null, null, null);
            assertEquals(BackupSessionStatus.COMPLETED, full.getStatus());
            assertTrue(full.isVerified());
            assertEquals(2, full.getProcessedFiles());
            assertTrue(Files.exists(Path.of(full.getArtifactPath())));

            // 2. Modify one file + add another -> Incremental Backup
            Thread.sleep(20);
            Files.writeString(sourceDir.resolve("docs/report.txt"), "Report v2 - updated content");
            Files.writeString(sourceDir.resolve("beta.txt"), "Beta v1");

            BackupSession inc = ctx.getBackupEngine().executeBackup(job, BackupType.INCREMENTAL, null, null, null);
            assertEquals(BackupSessionStatus.COMPLETED, inc.getStatus());
            assertEquals(full.getId(), inc.getBaseSessionId());
            assertEquals(2, inc.getProcessedFiles()); // report.txt + beta.txt only

            // 3. Modify alpha.txt -> Differential Backup (captures changes since FULL: report.txt, beta.txt, alpha.txt)
            Thread.sleep(20);
            Files.writeString(sourceDir.resolve("alpha.txt"), "Alpha v2");
            BackupSession diff = ctx.getBackupEngine().executeBackup(job, BackupType.DIFFERENTIAL, null, null, null);
            assertEquals(BackupSessionStatus.COMPLETED, diff.getStatus());
            assertEquals(full.getId(), diff.getBaseSessionId());
            assertEquals(3, diff.getProcessedFiles());

            // 4. Verify File Version History tracked 2 versions of report.txt
            List<FileVersion> versions = ctx.getVersionHistoryService().getVersionsForFile(job.getId(), "docs/report.txt");
            assertTrue(versions.size() >= 2);

            // 5. Point-in-time cumulative restore from incremental session
            List<BackedUpFileMetadata> incSnapshot = ctx.getRestoreEngine().getRestorableSnapshot(inc);
            assertEquals(3, incSnapshot.size()); // alpha v1 + report v2 + beta v1

            RestoreReport restoreReport = ctx.getRestoreEngine().restoreFiles(
                    inc, incSnapshot, false, restoreDir, true,
                    ConflictResolution.SKIP, null, null, null);
            assertEquals("COMPLETED", restoreReport.getStatus());
            assertEquals(3, restoreReport.getFilesRestored());
            assertEquals("Alpha v1", Files.readString(restoreDir.resolve("alpha.txt")));
            assertEquals("Report v2 - updated content", Files.readString(restoreDir.resolve("docs/report.txt")));
            assertEquals("Beta v1", Files.readString(restoreDir.resolve("beta.txt")));

            // 6. Conflict detection & SKIP vs RENAME without silent overwrite
            Files.writeString(restoreDir.resolve("alpha.txt"), "User Local Edit");
            List<Path> conflicts = ctx.getRestoreEngine().detectConflicts(incSnapshot, false, restoreDir, true);
            assertEquals(3, conflicts.size());

            RestoreReport skipReport = ctx.getRestoreEngine().restoreFiles(
                    inc, incSnapshot, false, restoreDir, true,
                    ConflictResolution.SKIP, null, null, null);
            assertEquals(3, skipReport.getFilesSkipped());
            assertEquals("User Local Edit", Files.readString(restoreDir.resolve("alpha.txt")));

            RestoreReport renameReport = ctx.getRestoreEngine().restoreFiles(
                    inc, incSnapshot.stream().filter(f -> f.getRelativePath().equals("alpha.txt")).toList(),
                    false, restoreDir, true,
                    ConflictResolution.RENAME, null, null, null);
            assertEquals(1, renameReport.getFilesRenamed());
            assertTrue(Files.exists(restoreDir.resolve("alpha (restored 1).txt")));
            assertEquals("User Local Edit", Files.readString(restoreDir.resolve("alpha.txt")));
        }
    }

    @Test
    void testBackupCancellationCleansTempAndNeverMarksCompleted() throws Exception {
        Path dbPath = tempRoot.resolve("cancel.db");
        Path sourceDir = tempRoot.resolve("srcCancel");
        Path destDir = tempRoot.resolve("dstCancel");
        Files.createDirectories(sourceDir);
        Files.createDirectories(destDir);
        Files.writeString(sourceDir.resolve("file1.txt"), "hello world");

        try (AppContext ctx = new AppContext(dbPath)) {
            BackupJob job = new BackupJob();
            job.setName("CancelJob");
            job.setSourcePaths(List.of(sourceDir.toString()));
            job.setDestinationPath(destDir.toString());
            ctx.getJobRepository().save(job);

            BackupExecutionHandle handle = new BackupExecutionHandle();
            handle.cancel();
            BackupSession session = ctx.getBackupEngine().executeBackup(job, BackupType.FULL, null, handle, null);
            assertEquals(BackupSessionStatus.CANCELLED, session.getStatus());
            assertNull(session.getArtifactPath());
        }
    }
}
