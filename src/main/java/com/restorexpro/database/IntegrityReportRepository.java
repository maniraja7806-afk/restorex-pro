package com.restorexpro.database;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.restorexpro.integrity.IntegrityIssue;
import com.restorexpro.integrity.IntegrityReport;
import com.restorexpro.integrity.IntegrityStatus;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class IntegrityReportRepository {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private final DatabaseManager db;

    public IntegrityReportRepository(DatabaseManager db) {
        this.db = db;
    }

    public void save(IntegrityReport r) {
        db.runInTransaction(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("""
                    INSERT INTO integrity_reports(
                        id, session_id, job_name, check_type, total_checked, valid_count,
                        missing_count, modified_count, corrupted_count, status, checked_at, summary_json
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """)) {
                ps.setString(1, r.getId());
                ps.setString(2, r.getSessionId());
                ps.setString(3, r.getJobName());
                ps.setString(4, r.getCheckType());
                ps.setLong(5, r.getTotalChecked());
                ps.setLong(6, r.getValidCount());
                ps.setLong(7, r.getMissingCount());
                ps.setLong(8, r.getModifiedCount());
                ps.setLong(9, r.getCorruptedCount());
                ps.setString(10, r.getStatus().name());
                ps.setLong(11, r.getCheckedAt());
                ps.setString(12, MAPPER.writeValueAsString(r.getIssues()));
                ps.executeUpdate();
            }
        });
    }

    public List<IntegrityReport> findAll() {
        List<IntegrityReport> list = new ArrayList<>();
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement("SELECT * FROM integrity_reports ORDER BY checked_at DESC");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                IntegrityReport r = new IntegrityReport();
                r.setId(rs.getString("id"));
                r.setSessionId(rs.getString("session_id"));
                r.setJobName(rs.getString("job_name"));
                r.setCheckType(rs.getString("check_type"));
                r.setTotalChecked(rs.getLong("total_checked"));
                r.setValidCount(rs.getLong("valid_count"));
                r.setMissingCount(rs.getLong("missing_count"));
                r.setModifiedCount(rs.getLong("modified_count"));
                r.setCorruptedCount(rs.getLong("corrupted_count"));
                r.setStatus(IntegrityStatus.valueOf(rs.getString("status")));
                r.setCheckedAt(rs.getLong("checked_at"));
                String json = rs.getString("summary_json");
                if (json != null && !json.isBlank()) {
                    try {
                        r.setIssues(MAPPER.readValue(json, new TypeReference<List<IntegrityIssue>>() {
                        }));
                    } catch (Exception ignored) {
                    }
                }
                list.add(r);
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed loading integrity reports", ex);
        }
        return list;
    }
}
