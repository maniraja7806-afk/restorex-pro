package com.restorexpro.database;

import com.restorexpro.restore.ConflictResolution;
import com.restorexpro.restore.RestoreReport;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class RestoreHistoryRepository {

    private final DatabaseManager db;

    public RestoreHistoryRepository(DatabaseManager db) {
        this.db = db;
    }

    public void save(RestoreReport report) {
        db.runInTransaction(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("""
                    INSERT INTO restore_history(
                        id, session_id, job_name, target_path, restore_to_original, conflict_policy,
                        files_restored, files_skipped, files_renamed, files_failed, bytes_restored,
                        status, started_at, completed_at, details
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """)) {
                ps.setString(1, report.getId());
                ps.setString(2, report.getSessionId());
                ps.setString(3, report.getJobName());
                ps.setString(4, report.getTargetPath());
                ps.setInt(5, report.isRestoreToOriginal() ? 1 : 0);
                ps.setString(6, report.getConflictPolicy().name());
                ps.setLong(7, report.getFilesRestored());
                ps.setLong(8, report.getFilesSkipped());
                ps.setLong(9, report.getFilesRenamed());
                ps.setLong(10, report.getFilesFailed());
                ps.setLong(11, report.getBytesRestored());
                ps.setString(12, report.getStatus());
                ps.setLong(13, report.getStartedAt());
                ps.setLong(14, report.getCompletedAt());
                ps.setString(15, String.join("\n", report.getLogMessages()));
                ps.executeUpdate();
            }
        });
    }

    public List<RestoreReport> findAll() {
        List<RestoreReport> list = new ArrayList<>();
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement("SELECT * FROM restore_history ORDER BY started_at DESC");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                RestoreReport r = new RestoreReport();
                r.setId(rs.getString("id"));
                r.setSessionId(rs.getString("session_id"));
                r.setJobName(rs.getString("job_name"));
                r.setTargetPath(rs.getString("target_path"));
                r.setRestoreToOriginal(rs.getInt("restore_to_original") == 1);
                r.setConflictPolicy(ConflictResolution.valueOf(rs.getString("conflict_policy")));
                r.setFilesRestored(rs.getLong("files_restored"));
                r.setFilesSkipped(rs.getLong("files_skipped"));
                r.setFilesRenamed(rs.getLong("files_renamed"));
                r.setFilesFailed(rs.getLong("files_failed"));
                r.setBytesRestored(rs.getLong("bytes_restored"));
                r.setStatus(rs.getString("status"));
                r.setStartedAt(rs.getLong("started_at"));
                r.setCompletedAt(rs.getLong("completed_at"));
                String details = rs.getString("details");
                if (details != null && !details.isBlank()) {
                    r.setLogMessages(new ArrayList<>(Arrays.asList(details.split("\\r?\\n"))));
                }
                list.add(r);
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed loading restore history", ex);
        }
        return list;
    }
}
