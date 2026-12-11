package com.restorexpro.database;

import com.restorexpro.notifications.AppNotification;
import com.restorexpro.notifications.NotificationSeverity;
import com.restorexpro.notifications.NotificationType;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * SQLite persistence for application notifications and activity alerts.
 */
public class NotificationRepository {

    private final DatabaseManager db;

    public NotificationRepository(DatabaseManager db) {
        this.db = db;
    }

    public void save(AppNotification notification) {
        db.runInTransaction(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("""
                    INSERT INTO notifications(id, type, severity, title, message, acknowledged, created_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                    """)) {
                ps.setString(1, notification.getId());
                ps.setString(2, notification.getType().name());
                ps.setString(3, notification.getSeverity().name());
                ps.setString(4, notification.getTitle());
                ps.setString(5, notification.getMessage());
                ps.setInt(6, notification.isAcknowledged() ? 1 : 0);
                ps.setLong(7, notification.getCreatedAt());
                ps.executeUpdate();
            }
        });
    }

    public List<AppNotification> findAll(int limit) {
        List<AppNotification> list = new ArrayList<>();
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "SELECT id, type, severity, title, message, acknowledged, created_at FROM notifications ORDER BY created_at DESC LIMIT ?")) {
            ps.setInt(1, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    AppNotification n = new AppNotification();
                    n.setId(rs.getString("id"));
                    n.setType(NotificationType.valueOf(rs.getString("type")));
                    n.setSeverity(NotificationSeverity.valueOf(rs.getString("severity")));
                    n.setTitle(rs.getString("title"));
                    n.setMessage(rs.getString("message"));
                    n.setAcknowledged(rs.getInt("acknowledged") == 1);
                    n.setCreatedAt(rs.getLong("created_at"));
                    list.add(n);
                }
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed querying notifications", ex);
        }
        return list;
    }

    public void acknowledge(String id) {
        db.runInTransaction(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("UPDATE notifications SET acknowledged = 1 WHERE id = ?")) {
                ps.setString(1, id);
                ps.executeUpdate();
            }
        });
    }

    public void acknowledgeAll() {
        db.runInTransaction(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("UPDATE notifications SET acknowledged = 1 WHERE acknowledged = 0")) {
                ps.executeUpdate();
            }
        });
    }

    public int countUnread() {
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement("SELECT COUNT(*) FROM notifications WHERE acknowledged = 0");
             ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getInt(1) : 0;
        } catch (SQLException ex) {
            return 0;
        }
    }
}
