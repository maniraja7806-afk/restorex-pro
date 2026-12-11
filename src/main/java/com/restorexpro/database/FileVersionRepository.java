package com.restorexpro.database;

import com.restorexpro.versioning.FileVersion;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class FileVersionRepository {

    private final DatabaseManager db;

    public FileVersionRepository(DatabaseManager db) {
        this.db = db;
    }

    public int nextVersionNumber(Connection conn, String jobId, String sourceRoot, String relativePath) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("""
                SELECT COALESCE(MAX(version_number), 0)
                FROM file_versions
                WHERE job_id = ? AND source_root = ? AND relative_path = ?
                """)) {
            ps.setString(1, jobId);
            ps.setString(2, sourceRoot);
            ps.setString(3, relativePath);
            try (ResultSet rs = ps.executeQuery()) {
                return (rs.next() ? rs.getInt(1) : 0) + 1;
            }
        }
    }

    public void saveBatch(Connection conn, List<FileVersion> versions) throws SQLException {
        if (versions == null || versions.isEmpty()) {
            return;
        }
        try (PreparedStatement ps = conn.prepareStatement("""
                INSERT INTO file_versions(
                    id, job_id, session_id, source_root, relative_path, version_number,
                    file_size, last_modified_ms, sha256_hash, entry_path, created_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """)) {
            for (FileVersion v : versions) {
                ps.setString(1, v.getId());
                ps.setString(2, v.getJobId());
                ps.setString(3, v.getSessionId());
                ps.setString(4, v.getSourceRoot());
                ps.setString(5, v.getRelativePath());
                ps.setInt(6, v.getVersionNumber());
                ps.setLong(7, v.getFileSize());
                ps.setLong(8, v.getLastModifiedMs());
                ps.setString(9, v.getSha256Hash());
                ps.setString(10, v.getEntryPath());
                ps.setLong(11, v.getCreatedAt());
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    public List<FileVersion> findVersions(String jobId, String relativePath) {
        List<FileVersion> list = new ArrayList<>();
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement("""
                     SELECT * FROM file_versions
                     WHERE job_id = ? AND relative_path = ?
                     ORDER BY version_number DESC, created_at DESC
                     """)) {
            ps.setString(1, jobId);
            ps.setString(2, relativePath);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(map(rs));
                }
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed loading file versions", ex);
        }
        return list;
    }

    public List<FileVersion> searchAllVersions(String query) {
        List<FileVersion> list = new ArrayList<>();
        String like = "%" + (query == null ? "" : query.trim().toLowerCase()) + "%";
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement("""
                     SELECT * FROM file_versions
                     WHERE LOWER(relative_path) LIKE ?
                     ORDER BY created_at DESC
                     LIMIT 500
                     """)) {
            ps.setString(1, like);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(map(rs));
                }
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed searching file versions", ex);
        }
        return list;
    }

    public int cleanupOldVersions(int maxVersionsPerFile) {
        if (maxVersionsPerFile < 1) {
            return 0;
        }
        return db.queryInTransaction(conn -> {
            String sql = """
                    DELETE FROM file_versions
                    WHERE id IN (
                        SELECT id FROM (
                            SELECT id,
                                   ROW_NUMBER() OVER (
                                       PARTITION BY job_id, source_root, relative_path
                                       ORDER BY version_number DESC, created_at DESC
                                   ) AS rn
                            FROM file_versions
                        ) ranked
                        WHERE rn > ?
                    )
                    """;
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setInt(1, maxVersionsPerFile);
                return ps.executeUpdate();
            }
        });
    }

    private FileVersion map(ResultSet rs) throws SQLException {
        FileVersion v = new FileVersion();
        v.setId(rs.getString("id"));
        v.setJobId(rs.getString("job_id"));
        v.setSessionId(rs.getString("session_id"));
        v.setSourceRoot(rs.getString("source_root"));
        v.setRelativePath(rs.getString("relative_path"));
        v.setVersionNumber(rs.getInt("version_number"));
        v.setFileSize(rs.getLong("file_size"));
        v.setLastModifiedMs(rs.getLong("last_modified_ms"));
        v.setSha256Hash(rs.getString("sha256_hash"));
        v.setEntryPath(rs.getString("entry_path"));
        v.setCreatedAt(rs.getLong("created_at"));
        return v;
    }
}
