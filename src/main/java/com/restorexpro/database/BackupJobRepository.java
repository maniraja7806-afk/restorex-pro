package com.restorexpro.database;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.restorexpro.backup.BackupJob;
import com.restorexpro.backup.BackupType;
import com.restorexpro.retention.RetentionPolicy;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class BackupJobRepository {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private final DatabaseManager db;

    public BackupJobRepository(DatabaseManager db) {
        this.db = db;
    }

    public void save(BackupJob job) {
        job.setUpdatedAt(System.currentTimeMillis());
        db.runInTransaction(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("""
                    INSERT INTO backup_jobs(
                        id, name, source_paths_json, destination_id, destination_path, backup_type,
                        include_patterns, exclude_patterns, compression_enabled, compression_level,
                        encryption_enabled, encryption_salt, encryption_verifier, retention_policy_json,
                        verify_after_backup, created_at, updated_at, last_run_at, last_status
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    ON CONFLICT(id) DO UPDATE SET
                        name = excluded.name,
                        source_paths_json = excluded.source_paths_json,
                        destination_id = excluded.destination_id,
                        destination_path = excluded.destination_path,
                        backup_type = excluded.backup_type,
                        include_patterns = excluded.include_patterns,
                        exclude_patterns = excluded.exclude_patterns,
                        compression_enabled = excluded.compression_enabled,
                        compression_level = excluded.compression_level,
                        encryption_enabled = excluded.encryption_enabled,
                        encryption_salt = excluded.encryption_salt,
                        encryption_verifier = excluded.encryption_verifier,
                        retention_policy_json = excluded.retention_policy_json,
                        verify_after_backup = excluded.verify_after_backup,
                        updated_at = excluded.updated_at,
                        last_run_at = excluded.last_run_at,
                        last_status = excluded.last_status
                    """)) {
                ps.setString(1, job.getId());
                ps.setString(2, job.getName());
                ps.setString(3, MAPPER.writeValueAsString(job.getSourcePaths()));
                ps.setString(4, job.getDestinationId());
                ps.setString(5, job.getDestinationPath());
                ps.setString(6, job.getBackupType().name());
                ps.setString(7, job.getIncludePatterns());
                ps.setString(8, job.getExcludePatterns());
                ps.setInt(9, job.isCompressionEnabled() ? 1 : 0);
                ps.setInt(10, job.getCompressionLevel());
                ps.setInt(11, job.isEncryptionEnabled() ? 1 : 0);
                ps.setString(12, job.getEncryptionSalt());
                ps.setString(13, job.getEncryptionVerifier());
                ps.setString(14, MAPPER.writeValueAsString(job.getRetentionPolicy()));
                ps.setInt(15, job.isVerifyAfterBackup() ? 1 : 0);
                ps.setLong(16, job.getCreatedAt());
                ps.setLong(17, job.getUpdatedAt());
                ps.setLong(18, job.getLastRunAt());
                ps.setString(19, job.getLastStatus());
                ps.executeUpdate();
            }
        });
    }

    public List<BackupJob> findAll() {
        List<BackupJob> jobs = new ArrayList<>();
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement("SELECT * FROM backup_jobs ORDER BY updated_at DESC");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                jobs.add(map(rs));
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed loading backup jobs", ex);
        }
        return jobs;
    }

    public Optional<BackupJob> findById(String id) {
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement("SELECT * FROM backup_jobs WHERE id = ?")) {
            ps.setString(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed loading backup job " + id, ex);
        }
    }

    public void delete(String id) {
        db.runInTransaction(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM backup_jobs WHERE id = ?")) {
                ps.setString(1, id);
                ps.executeUpdate();
            }
        });
    }

    private BackupJob map(ResultSet rs) throws SQLException {
        BackupJob job = new BackupJob();
        job.setId(rs.getString("id"));
        job.setName(rs.getString("name"));
        try {
            job.setSourcePaths(MAPPER.readValue(rs.getString("source_paths_json"), new TypeReference<>() {
            }));
        } catch (Exception ignored) {
            job.setSourcePaths(List.of());
        }
        job.setDestinationId(rs.getString("destination_id"));
        job.setDestinationPath(rs.getString("destination_path"));
        job.setBackupType(BackupType.valueOf(rs.getString("backup_type")));
        job.setIncludePatterns(rs.getString("include_patterns"));
        job.setExcludePatterns(rs.getString("exclude_patterns"));
        job.setCompressionEnabled(rs.getInt("compression_enabled") == 1);
        job.setCompressionLevel(rs.getInt("compression_level"));
        job.setEncryptionEnabled(rs.getInt("encryption_enabled") == 1);
        job.setEncryptionSalt(rs.getString("encryption_salt"));
        job.setEncryptionVerifier(rs.getString("encryption_verifier"));
        String retentionJson = rs.getString("retention_policy_json");
        if (retentionJson != null && !retentionJson.isBlank()) {
            try {
                job.setRetentionPolicy(MAPPER.readValue(retentionJson, RetentionPolicy.class));
            } catch (Exception ignored) {
                job.setRetentionPolicy(new RetentionPolicy());
            }
        }
        job.setVerifyAfterBackup(rs.getInt("verify_after_backup") == 1);
        job.setCreatedAt(rs.getLong("created_at"));
        job.setUpdatedAt(rs.getLong("updated_at"));
        job.setLastRunAt(rs.getLong("last_run_at"));
        job.setLastStatus(rs.getString("last_status"));
        return job;
    }
}
