package com.restorexpro.tests;

import com.restorexpro.app.AppContext;
import com.restorexpro.backup.BackupJob;
import com.restorexpro.backup.BackupSession;
import com.restorexpro.backup.BackupSessionStatus;
import com.restorexpro.backup.BackupType;
import com.restorexpro.compression.ArchiveManager;
import com.restorexpro.encryption.EncryptionService;
import com.restorexpro.integrity.HashUtils;
import com.restorexpro.integrity.IntegrityReport;
import com.restorexpro.integrity.IntegrityStatus;
import com.restorexpro.restore.ConflictResolution;
import com.restorexpro.restore.RestoreReport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class IntegrityEncryptionCompressionTest {

    @TempDir
    Path tempRoot;

    @Test
    void testStreamingSha256AndArchiveCompressionExtraction() throws Exception {
        Path src = tempRoot.resolve("src");
        Path out = tempRoot.resolve("extracted");
        Files.createDirectories(src);
        Path f1 = src.resolve("a.txt");
        Path f2 = src.resolve("b.bin");
        Files.writeString(f1, "RestoreX Pro Compression Test Payload ".repeat(50));
        byte[] bin = new byte[128 * 1024];
        for (int i = 0; i < bin.length; i++) {
            bin[i] = (byte) (i * 31);
        }
        Files.write(f2, bin);

        String h1 = HashUtils.sha256(f1);
        String h2 = HashUtils.sha256(f2);

        ArchiveManager am = new ArchiveManager();
        Path zip = tempRoot.resolve("test.zip");
        var digests = am.createZipArchive(
                List.of(new ArchiveManager.ArchiveInputItem(f1, "a.txt"),
                        new ArchiveManager.ArchiveInputItem(f2, "sub/b.bin")),
                zip, 9, null, null);

        assertEquals(h1, digests.get("a.txt").sha256Hash());
        assertEquals(h2, digests.get("sub/b.bin").sha256Hash());
        assertEquals(2, am.listEntries(zip).size());

        List<String> extracted = am.extractEntries(zip, Set.of("sub/b.bin"), out);
        assertEquals(List.of("sub/b.bin"), extracted);
        assertEquals(h2, HashUtils.sha256(out.resolve("sub/b.bin")));
    }

    @Test
    void testAesGcmEncryptionWrongPasswordFailsAndEncryptedBackupRestores() throws Exception {
        Path dbPath = tempRoot.resolve("enc.db");
        Path srcDir = tempRoot.resolve("srcEnc");
        Path dstDir = tempRoot.resolve("dstEnc");
        Path restoreDir = tempRoot.resolve("resEnc");
        Files.createDirectories(srcDir);
        Files.createDirectories(dstDir);
        Files.writeString(srcDir.resolve("secret.txt"), "Top secret financial ledger 2026");

        char[] password = "CorrectHorseBatteryStaple!".toCharArray();
        char[] wrongPassword = "WrongPassword123".toCharArray();

        try (AppContext ctx = new AppContext(dbPath)) {
            EncryptionService enc = ctx.getEncryptionService();
            EncryptionService.PasswordVerifier pv = enc.createPasswordVerifier(password);
            assertTrue(enc.verifyPassword(password, pv.saltBase64(), pv.verifierBase64()));
            assertFalse(enc.verifyPassword(wrongPassword, pv.saltBase64(), pv.verifierBase64()));

            BackupJob job = new BackupJob();
            job.setName("EncryptedVault");
            job.setSourcePaths(List.of(srcDir.toString()));
            job.setDestinationPath(dstDir.toString());
            job.setBackupType(BackupType.FULL);
            job.setCompressionEnabled(true);
            job.setEncryptionEnabled(true);
            job.setEncryptionSalt(pv.saltBase64());
            job.setEncryptionVerifier(pv.verifierBase64());
            job.setVerifyAfterBackup(false);
            ctx.getJobRepository().save(job);

            BackupSession session = ctx.getBackupEngine().executeBackup(job, BackupType.FULL, password, null, null);
            assertEquals(BackupSessionStatus.COMPLETED, session.getStatus());
            assertTrue(session.getArtifactPath().endsWith(".rxenc"));

            // Verify with right password succeeds
            IntegrityReport okReport = ctx.getIntegrityChecker().verifySession(session, password);
            assertEquals(IntegrityStatus.VERIFIED, okReport.getStatus());

            // Verify with wrong password fails authentication cleanly
            IntegrityReport badPwReport = ctx.getIntegrityChecker().verifySession(session, wrongPassword);
            assertEquals(IntegrityStatus.CORRUPTED, badPwReport.getStatus());

            // Restore encrypted backup with correct password
            var snapshot = ctx.getRestoreEngine().getRestorableSnapshot(session);
            RestoreReport rr = ctx.getRestoreEngine().restoreFiles(
                    session, snapshot, false, restoreDir, true,
                    ConflictResolution.OVERWRITE, null, s -> password, null);
            assertEquals("COMPLETED", rr.getStatus());
            assertEquals("Top secret financial ledger 2026", Files.readString(restoreDir.resolve("secret.txt")));
        }
    }

    @Test
    void testIntegrityCheckerDetectsCorruptionAndSourceModifications() throws Exception {
        Path dbPath = tempRoot.resolve("int.db");
        Path srcDir = tempRoot.resolve("srcInt");
        Path dstDir = tempRoot.resolve("dstInt");
        Files.createDirectories(srcDir);
        Files.createDirectories(dstDir);
        Path doc = srcDir.resolve("ledger.txt");
        Files.writeString(doc, "Original content");

        try (AppContext ctx = new AppContext(dbPath)) {
            BackupJob job = new BackupJob();
            job.setName("IntegrityJob");
            job.setSourcePaths(List.of(srcDir.toString()));
            job.setDestinationPath(dstDir.toString());
            job.setCompressionEnabled(false); // raw file mode to test direct corruption easily
            job.setVerifyAfterBackup(true);
            ctx.getJobRepository().save(job);

            BackupSession session = ctx.getBackupEngine().executeBackup(job, BackupType.FULL, null, null, null);
            assertTrue(session.isVerified());

            // Modify source -> source vs backup detects MODIFIED_FILES
            Files.writeString(doc, "Source was edited");
            IntegrityReport srcDiff = ctx.getIntegrityChecker().compareSourceVsBackup(session);
            assertEquals(IntegrityStatus.MODIFIED_FILES, srcDiff.getStatus());
            assertEquals(1, srcDiff.getModifiedCount());

            // Corrupt backup copy -> verifySession detects CORRUPTED
            Path storedCopy = Path.of(session.getArtifactPath()).resolve("ledger.txt");
            Files.writeString(storedCopy, "Bit-rotted content");
            IntegrityReport corruptReport = ctx.getIntegrityChecker().verifySession(session, null);
            assertEquals(IntegrityStatus.CORRUPTED, corruptReport.getStatus());
            assertEquals(1, corruptReport.getCorruptedCount());

            // Also verify direct encryption tamper fails GCM tag
            Path plain = tempRoot.resolve("plain.dat");
            Path cipher = tempRoot.resolve("plain.rxenc");
            Path dec = tempRoot.resolve("plain.dec");
            Files.writeString(plain, "Authenticated content");
            ctx.getEncryptionService().encryptFile(plain, cipher, "pw".toCharArray());
            byte[] bytes = Files.readAllBytes(cipher);
            bytes[bytes.length - 1] ^= 0x5A;
            Files.write(cipher, bytes);
            assertThrows(IOException.class, () -> ctx.getEncryptionService().decryptFile(cipher, dec, "pw".toCharArray()));
        }
    }
}
