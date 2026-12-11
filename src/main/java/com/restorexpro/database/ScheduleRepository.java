package com.restorexpro.database;

import com.restorexpro.scheduler.BackupSchedule;
import com.restorexpro.scheduler.MissedJobPolicy;
import com.restorexpro.scheduler.ScheduleFrequency;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class ScheduleRepository {

    private final DatabaseManager db;

    public ScheduleRepository(DatabaseManager db) {
        this.db = db;
    }

    public void save(BackupSchedule s) {
        db.runInTransaction(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("""
                    INSERT INTO schedules(
                        id, job_id, job_name, frequency, days_of_week, day_of_month, interval_minutes,
                        start_time, run_date, enabled, missed_policy, windows_task_name,
                        last_run_at, next_run_at, last_status, created_at
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    ON CONFLICT(id) DO UPDATE SET
                        job_id = excluded.job_id,
                        job_name = excluded.job_name,
                        frequency = excluded.frequency,
                        days_of_week = excluded.days_of_week,
                        day_of_month = excluded.day_of_month,
                        interval_minutes = excluded.interval_minutes,
                        start_time = excluded.start_time,
                        run_date = excluded.run_date,
                        enabled = excluded.enabled,
                        missed_policy = excluded.missed_policy,
                        windows_task_name = excluded.windows_task_name,
                        last_run_at = excluded.last_run_at,
                        next_run_at = excluded.next_run_at,
                        last_status = excluded.last_status
                    """)) {
                ps.setString(1, s.getId());
                ps.setString(2, s.getJobId());
                ps.setString(3, s.getJobName());
                ps.setString(4, s.getFrequency().name());
                ps.setString(5, s.getDaysOfWeek());
                ps.setInt(6, s.getDayOfMonth());
                ps.setInt(7, s.getIntervalMinutes());
                ps.setString(8, s.getStartTime());
                ps.setString(9, s.getRunDate());
                ps.setInt(10, s.isEnabled() ? 1 : 0);
                ps.setString(11, s.getMissedPolicy().name());
                ps.setString(12, s.getWindowsTaskName());
                ps.setLong(13, s.getLastRunAt());
                ps.setLong(14, s.getNextRunAt());
                ps.setString(15, s.getLastStatus());
                ps.setLong(16, s.getCreatedAt());
                ps.executeUpdate();
            }
        });
    }

    public List<BackupSchedule> findAll() {
        List<BackupSchedule> list = new ArrayList<>();
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement("SELECT * FROM schedules ORDER BY created_at DESC");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(map(rs));
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed loading schedules", ex);
        }
        return list;
    }

    public void delete(String id) {
        db.runInTransaction(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM schedules WHERE id = ?")) {
                ps.setString(1, id);
                ps.executeUpdate();
            }
        });
    }

    private BackupSchedule map(ResultSet rs) throws SQLException {
        BackupSchedule s = new BackupSchedule();
        s.setId(rs.getString("id"));
        s.setJobId(rs.getString("job_id"));
        s.setJobName(rs.getString("job_name"));
        s.setFrequency(ScheduleFrequency.valueOf(rs.getString("frequency")));
        s.setDaysOfWeek(rs.getString("days_of_week"));
        s.setDayOfMonth(rs.getInt("day_of_month"));
        s.setIntervalMinutes(rs.getInt("interval_minutes"));
        s.setStartTime(rs.getString("start_time"));
        s.setRunDate(rs.getString("run_date"));
        s.setEnabled(rs.getInt("enabled") == 1);
        s.setMissedPolicy(MissedJobPolicy.valueOf(rs.getString("missed_policy")));
        s.setWindowsTaskName(rs.getString("windows_task_name"));
        s.setLastRunAt(rs.getLong("last_run_at"));
        s.setNextRunAt(rs.getLong("next_run_at"));
        s.setLastStatus(rs.getString("last_status"));
        s.setCreatedAt(rs.getLong("created_at"));
        return s;
    }
}
