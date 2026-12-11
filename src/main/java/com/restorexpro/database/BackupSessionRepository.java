package com.restorexpro.database;

import com.restorexpro.backup.BackupSession;
import com.restorexpro.backup.BackupSessionStatus;
import com.restorexpro.backup.BackupType;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class BackupSessionRepository {

    private final DatabaseManager db;

    public BackupSessionRepository(DatabaseManager db) {
        this.db = db;
    }

    public void save(BackupSession s) {
        db.runInTransaction(conn -> save(conn, s));
    }

    public void save(Connection conn, BackupSession s) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("""
                INSERT INTO backup_sessions(
                    id, job_id, job_name, backup_type, base_session_id, status, destination_path,
                    artifact_path, is_compressed, is_encrypted, encryption_salt, encryption_nonce,
                    total_files, processed_files, skipped_files, failed_files, total_bytes,
                    stored_bytes, manifest_hash, verified, last_verified_at, started_at, completed_at, error_message
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(id) DO UPDATE SET
                    status = excluded.status,
                    artifact_path = excluded.artifact_path,
                    encryption_salt = excluded.encryption_salt,
                    encryption_nonce = excluded.encryption_nonce,
                    total_files = excluded.total_files,
                    processed_files = excluded.processed_files,
                    skipped_files = excluded.skipped_files,
                    failed_files = excluded.failed_files,
                    total_bytes = excluded.total_bytes,
                    stored_bytes = excluded.stored_bytes,
                    manifest_hash = excluded.manifest_hash,
                    verified = excluded.verified,
                    last_verified_at = excluded.last_verified_at,
                    completed_at = excluded.completed_at,
                    error_message = excluded.error_message
                """)) {
            ps.setString(1, s.getId());
            ps.setString(2, s.getJobId());
            ps.setString(3, s.getJobName());
            ps.setString(4, s.getBackupType().name());
            ps.setString(5, s.getBaseSessionId());
            ps.setString(6, s.getStatus().name());
            ps.setString(7, s.getDestinationPath());
            ps.setString(8, s.getArtifactPath());
            ps.setInt(9, s.isCompressed() ? 1 : 0);
            ps.setInt(10, s.isEncrypted() ? 1 : 0);
            ps.setString(11, s.getEncryptionSalt());
            ps.setString(12, s.getEncryptionNonce());
            ps.setLong(13, s.getTotalFiles());
            ps.setLong(14, s.getProcessedFiles());
            ps.setLong(15, s.getSkippedFiles());
            ps.setLong(16, s.getFailedFiles());
            ps.setLong(17, s.getTotalBytes());
            ps.setLong(18, s.getStoredBytes());
            ps.setString(19, s.getManifestHash());
            ps.setInt(20, s.isVerified() ? 1 : 0);
            ps.setLong(21, s.getLastVerifiedAt());
            ps.setLong(22, s.getStartedAt());
            ps.setLong(23, s.getCompletedAt());
            ps.setString(24, s.getErrorMessage());
            ps.executeUpdate();
        }
    }

    public List<BackupSession> findAll() {
        List<BackupSession> list = new ArrayList<>();
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement("SELECT * FROM backup_sessions ORDER BY started_at DESC");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(map(rs));
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed loading backup sessions", ex);
        }
        return list;
    }

    public List<BackupSession> findByJobId(String jobId) {
        List<BackupSession> list = new ArrayList<>();
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement("SELECT * FROM backup_sessions WHERE job_id = ? ORDER BY started_at DESC")) {
            ps.setString(1, jobId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(map(rs));
                }
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed loading sessions for job " + jobId, ex);
        }
        return list;
    }

    public Optional<BackupSession> findById(String id) {
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement("SELECT * FROM backup_sessions WHERE id = ?")) {
            ps.setString(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed loading session " + id, ex);
        }
    }

    public Optional<BackupSession> findLatestCompleted(String jobId) {
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "SELECT * FROM backup_sessions WHERE job_id = ? AND status = 'COMPLETED' ORDER BY started_at DESC LIMIT 1")) {
            ps.setString(1, jobId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed finding latest completed session", ex);
        }
    }

    public Optional<BackupSession> findLatestCompletedFull(String jobId) {
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "SELECT * FROM backup_sessions WHERE job_id = ? AND status = 'COMPLETED' AND backup_type = 'FULL' ORDER BY started_at DESC LIMIT 1")) {
            ps.setString(1, jobId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed finding latest completed FULL session", ex);
        }
    }

    public List<BackupSession> findUnfinishedSessions() {
        List<BackupSession> list = new ArrayList<>();
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "SELECT * FROM backup_sessions WHERE status IN ('RUNNING', 'PAUSED') ORDER BY started_at DESC");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(map(rs));
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed finding unfinished sessions", ex);
        }
        return list;
    }

    public int markUnfinishedAsInterrupted() {
        return db.queryInTransaction(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("""
                    UPDATE backup_sessions
                    SET status = 'INTERRUPTED',
                        completed_at = ?,
                        error_message = COALESCE(error_message, 'Application closed before backup completed; marked interrupted for safe recovery.')
                    WHERE status IN ('RUNNING', 'PAUSED')
                    """)) {
                ps.setLong(1, System.currentTimeMillis());
                return ps.executeUpdate();
            }
        });
    }

    public void delete(String sessionId) {
        db.runInTransaction(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM backup_sessions WHERE id = ?")) {
                ps.setString(1, sessionId);
                ps.executeUpdate();
            }
        });
    }

    private BackupSession map(ResultSet rs) throws SQLException {
        BackupSession s = new BackupSession();
        s.setId(rs.getString("id"));
        s.setJobId(rs.getString("job_id"));
        s.setJobName(rs.getString("job_name"));
        s.setBackupType(BackupType.valueOf(rs.getString("backup_type")));
        s.setBaseSessionId(rs.getString("base_session_id"));
        s.setStatus(BackupSessionStatus.valueOf(rs.getString("status")));
        s.setDestinationPath(rs.getString("destination_path"));
        s.setArtifactPath(rs.getString("artifact_path"));
        s.setCompressed(rs.getInt("is_compressed") == 1);
        s.setEncrypted(rs.getInt("is_encrypted") == 1);
        s.setEncryptionSalt(rs.getString("encryption_salt"));
        s.setEncryptionNonce(rs.getString("encryption_nonce"));
        s.setTotalFiles(rs.getLong("total_files"));
        s.setProcessedFiles(rs.getLong("processed_files"));
        s.setSkippedFiles(rs.getLong("skipped_files"));
        s.setFailedFiles(rs.getLong("failed_files"));
        s.setTotalBytes(rs.getLong("total_bytes"));
        s.setStoredBytes(rs.getLong("stored_bytes"));
        s.setManifestHash(rs.getString("manifest_hash"));
        s.setVerified(rs.getInt("verified") == 1);
        s.setLastVerifiedAt(rs.getLong("last_verified_at"));
        s.setStartedAt(rs.getLong("started_at"));
        s.setCompletedAt(rs.getLong("completed_at"));
        s.setErrorMessage(rs.getString("error_message"));
        return s;
    }
}
