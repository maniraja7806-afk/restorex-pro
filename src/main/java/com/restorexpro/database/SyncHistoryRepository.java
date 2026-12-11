package com.restorexpro.database;

import com.restorexpro.sync.SyncMode;
import com.restorexpro.sync.SyncReport;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class SyncHistoryRepository {

    private final DatabaseManager db;

    public SyncHistoryRepository(DatabaseManager db) {
        this.db = db;
    }

    public void save(SyncReport r) {
        db.runInTransaction(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("""
                    INSERT INTO sync_history(
                        id, name, source_path, target_path, sync_mode, exclude_patterns,
                        files_copied, files_updated, files_deleted, conflicts_detected,
                        conflicts_unresolved, status, started_at, completed_at, details
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """)) {
                ps.setString(1, r.getId());
                ps.setString(2, r.getName());
                ps.setString(3, r.getSourcePath());
                ps.setString(4, r.getTargetPath());
                ps.setString(5, r.getMode().name());
                ps.setString(6, r.getExcludePatterns());
                ps.setLong(7, r.getFilesCopied());
                ps.setLong(8, r.getFilesUpdated());
                ps.setLong(9, r.getFilesDeleted());
                ps.setLong(10, r.getConflictsDetected());
                ps.setLong(11, r.getConflictsUnresolved());
                ps.setString(12, r.getStatus());
                ps.setLong(13, r.getStartedAt());
                ps.setLong(14, r.getCompletedAt());
                ps.setString(15, String.join("\n", r.getDetails()));
                ps.executeUpdate();
            }
        });
    }

    public List<SyncReport> findAll() {
        List<SyncReport> list = new ArrayList<>();
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement("SELECT * FROM sync_history ORDER BY started_at DESC");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                SyncReport r = new SyncReport();
                r.setId(rs.getString("id"));
                r.setName(rs.getString("name"));
                r.setSourcePath(rs.getString("source_path"));
                r.setTargetPath(rs.getString("target_path"));
                r.setMode(SyncMode.valueOf(rs.getString("sync_mode")));
                r.setExcludePatterns(rs.getString("exclude_patterns"));
                r.setFilesCopied(rs.getLong("files_copied"));
                r.setFilesUpdated(rs.getLong("files_updated"));
                r.setFilesDeleted(rs.getLong("files_deleted"));
                r.setConflictsDetected(rs.getLong("conflicts_detected"));
                r.setConflictsUnresolved(rs.getLong("conflicts_unresolved"));
                r.setStatus(rs.getString("status"));
                r.setStartedAt(rs.getLong("started_at"));
                r.setCompletedAt(rs.getLong("completed_at"));
                String details = rs.getString("details");
                if (details != null && !details.isBlank()) {
                    r.setDetails(new ArrayList<>(Arrays.asList(details.split("\\r?\\n"))));
                }
                list.add(r);
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed loading sync history", ex);
        }
        return list;
    }
}
