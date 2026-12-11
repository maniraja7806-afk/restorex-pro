package com.restorexpro.database;

import com.restorexpro.storage.DestinationType;
import com.restorexpro.storage.StorageDestination;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class DestinationRepository {

    private final DatabaseManager db;

    public DestinationRepository(DatabaseManager db) {
        this.db = db;
    }

    public void save(StorageDestination dest) {
        db.runInTransaction(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("""
                    INSERT INTO storage_destinations(id, label, path, destination_type, last_available, total_bytes, free_bytes, last_checked_at, created_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                    ON CONFLICT(id) DO UPDATE SET
                        label = excluded.label,
                        path = excluded.path,
                        destination_type = excluded.destination_type,
                        last_available = excluded.last_available,
                        total_bytes = excluded.total_bytes,
                        free_bytes = excluded.free_bytes,
                        last_checked_at = excluded.last_checked_at
                    """)) {
                ps.setString(1, dest.getId());
                ps.setString(2, dest.getLabel());
                ps.setString(3, dest.getPath());
                ps.setString(4, dest.getDestinationType().name());
                ps.setInt(5, dest.isAvailable() ? 1 : 0);
                ps.setLong(6, dest.getTotalBytes());
                ps.setLong(7, dest.getFreeBytes());
                ps.setLong(8, dest.getLastCheckedAt());
                ps.setLong(9, dest.getCreatedAt());
                ps.executeUpdate();
            }
        });
    }

    public List<StorageDestination> findAll() {
        List<StorageDestination> list = new ArrayList<>();
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement("SELECT * FROM storage_destinations ORDER BY created_at DESC");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(map(rs));
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed loading destinations", ex);
        }
        return list;
    }

    public Optional<StorageDestination> findByPath(String path) {
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement("SELECT * FROM storage_destinations WHERE path = ?")) {
            ps.setString(1, path);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed finding destination by path", ex);
        }
    }

    public void delete(String id) {
        db.runInTransaction(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM storage_destinations WHERE id = ?")) {
                ps.setString(1, id);
                ps.executeUpdate();
            }
        });
    }

    private StorageDestination map(ResultSet rs) throws SQLException {
        StorageDestination d = new StorageDestination();
        d.setId(rs.getString("id"));
        d.setLabel(rs.getString("label"));
        d.setPath(rs.getString("path"));
        d.setDestinationType(DestinationType.valueOf(rs.getString("destination_type")));
        d.setAvailable(rs.getInt("last_available") == 1);
        d.setTotalBytes(rs.getLong("total_bytes"));
        d.setFreeBytes(rs.getLong("free_bytes"));
        d.setLastCheckedAt(rs.getLong("last_checked_at"));
        d.setCreatedAt(rs.getLong("created_at"));
        return d;
    }
}
