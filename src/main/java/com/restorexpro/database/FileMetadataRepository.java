package com.restorexpro.database;

import com.restorexpro.backup.BackedUpFileMetadata;
import com.restorexpro.backup.FileChangeType;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class FileMetadataRepository {

    private final DatabaseManager db;

    public FileMetadataRepository(DatabaseManager db) {
        this.db = db;
    }

    public void saveBatch(Connection conn, List<BackedUpFileMetadata> items) throws SQLException {
        if (items == null || items.isEmpty()) {
            return;
        }
        try (PreparedStatement ps = conn.prepareStatement("""
                INSERT INTO file_metadata(
                    id, session_id, job_id, source_root, relative_path, file_name,
                    file_extension, file_size, last_modified_ms, sha256_hash, entry_path, change_type, backed_up_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """)) {
            for (BackedUpFileMetadata m : items) {
                ps.setString(1, m.getId());
                ps.setString(2, m.getSessionId());
                ps.setString(3, m.getJobId());
                ps.setString(4, m.getSourceRoot());
                ps.setString(5, m.getRelativePath());
                ps.setString(6, m.getFileName());
                ps.setString(7, m.getFileExtension());
                ps.setLong(8, m.getFileSize());
                ps.setLong(9, m.getLastModifiedMs());
                ps.setString(10, m.getSha256Hash());
                ps.setString(11, m.getEntryPath());
                ps.setString(12, m.getChangeType().name());
                ps.setLong(13, m.getBackedUpAt());
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    public List<BackedUpFileMetadata> findBySessionId(String sessionId) {
        List<BackedUpFileMetadata> list = new ArrayList<>();
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "SELECT * FROM file_metadata WHERE session_id = ? ORDER BY relative_path ASC")) {
            ps.setString(1, sessionId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(map(rs));
                }
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed loading file metadata for session " + sessionId, ex);
        }
        return list;
    }

    /**
     * Reconstructs the latest catalog state of each file for a job up to (and including) a target completed session,
     * or up to the latest completed session when sessionStartedAtMax <= 0.
     * Used for Incremental delta calculations and for point-in-time Restore.
     */
    public Map<String, BackedUpFileMetadata> findCatalogSnapshotForJob(String jobId, long sessionStartedAtMax) {
        Map<String, BackedUpFileMetadata> map = new LinkedHashMap<>();
        String sql = """
                SELECT fm.*
                FROM file_metadata fm
                JOIN backup_sessions bs ON bs.id = fm.session_id
                WHERE fm.job_id = ?
                  AND bs.status = 'COMPLETED'
                  AND (? <= 0 OR bs.started_at <= ?)
                ORDER BY bs.started_at ASC, fm.backed_up_at ASC
                """;
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, jobId);
            ps.setLong(2, sessionStartedAtMax);
            ps.setLong(3, sessionStartedAtMax);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    BackedUpFileMetadata item = map(rs);
                    String key = item.getSourceRoot() + "|" + item.getRelativePath();
                    if (item.getChangeType() == FileChangeType.DELETED) {
                        map.remove(key);
                    } else {
                        map.put(key, item);
                    }
                }
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed building catalog snapshot for job " + jobId, ex);
        }
        return map;
    }

    public List<BackedUpFileMetadata> searchFiles(String query, String jobIdFilter) {
        List<BackedUpFileMetadata> list = new ArrayList<>();
        String like = "%" + (query == null ? "" : query.trim().toLowerCase()) + "%";
        String sql = """
                SELECT fm.*
                FROM file_metadata fm
                JOIN backup_sessions bs ON bs.id = fm.session_id
                WHERE bs.status = 'COMPLETED'
                  AND fm.change_type != 'DELETED'
                  AND (? IS NULL OR ? = '' OR fm.job_id = ?)
                  AND (LOWER(fm.file_name) LIKE ? OR LOWER(fm.relative_path) LIKE ?)
                ORDER BY bs.started_at DESC, fm.relative_path ASC
                LIMIT 500
                """;
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, jobIdFilter);
            ps.setString(2, jobIdFilter);
            ps.setString(3, jobIdFilter);
            ps.setString(4, like);
            ps.setString(5, like);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(map(rs));
                }
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed searching backed up files", ex);
        }
        return list;
    }

    public Map<String, Long> aggregateSizeByExtension() {
        Map<String, Long> map = new LinkedHashMap<>();
        String sql = """
                SELECT LOWER(CASE WHEN file_extension = '' THEN '(no ext)' ELSE file_extension END) AS ext,
                       SUM(file_size) AS total_sz
                FROM file_metadata fm
                JOIN backup_sessions bs ON bs.id = fm.session_id
                WHERE bs.status = 'COMPLETED' AND fm.change_type IN ('ADDED', 'MODIFIED')
                GROUP BY ext
                ORDER BY total_sz DESC
                LIMIT 12
                """;
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                map.put(rs.getString("ext"), rs.getLong("total_sz"));
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed aggregating file types", ex);
        }
        return map;
    }

    private BackedUpFileMetadata map(ResultSet rs) throws SQLException {
        BackedUpFileMetadata m = new BackedUpFileMetadata();
        m.setId(rs.getString("id"));
        m.setSessionId(rs.getString("session_id"));
        m.setJobId(rs.getString("job_id"));
        m.setSourceRoot(rs.getString("source_root"));
        m.setRelativePath(rs.getString("relative_path"));
        m.setFileName(rs.getString("file_name"));
        m.setFileExtension(rs.getString("file_extension"));
        m.setFileSize(rs.getLong("file_size"));
        m.setLastModifiedMs(rs.getLong("last_modified_ms"));
        m.setSha256Hash(rs.getString("sha256_hash"));
        m.setEntryPath(rs.getString("entry_path"));
        m.setChangeType(FileChangeType.valueOf(rs.getString("change_type")));
        m.setBackedUpAt(rs.getLong("backed_up_at"));
        return m;
    }
}
