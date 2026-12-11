package com.restorexpro.database;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Manages SQLite connections, PRAGMA configuration, schema migrations, and atomic transactions.
 */
public final class DatabaseManager {

    private static final Logger LOG = LoggerFactory.getLogger(DatabaseManager.class);

    static {
        try {
            Class.forName("org.sqlite.JDBC");
        } catch (ClassNotFoundException ignored) {
        }
    }

    private final Path dbPath;
    private final String jdbcUrl;

    public DatabaseManager(Path dbPath) {
        this.dbPath = dbPath.toAbsolutePath().normalize();
        this.jdbcUrl = "jdbc:sqlite:" + this.dbPath;
        initialize();
    }

    public Path getDbPath() {
        return dbPath;
    }

    public Connection getConnection() throws SQLException {
        Connection conn = DriverManager.getConnection(jdbcUrl);
        try (Statement st = conn.createStatement()) {
            st.execute("PRAGMA foreign_keys = ON;");
            st.execute("PRAGMA busy_timeout = 5000;");
            st.execute("PRAGMA journal_mode = WAL;");
        }
        return conn;
    }

    public void runInTransaction(SqlConsumer<Connection> work) {
        try (Connection conn = getConnection()) {
            boolean prevAuto = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try {
                work.accept(conn);
                conn.commit();
            } catch (Exception ex) {
                try {
                    conn.rollback();
                } catch (SQLException rollbackEx) {
                    ex.addSuppressed(rollbackEx);
                }
                throw new IllegalStateException("Database transaction failed", ex);
            } finally {
                try {
                    conn.setAutoCommit(prevAuto);
                } catch (SQLException ignored) {
                }
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Unable to open SQLite connection", ex);
        }
    }

    public <T> T queryInTransaction(SqlFunction<Connection, T> work) {
        try (Connection conn = getConnection()) {
            boolean prevAuto = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try {
                T result = work.apply(conn);
                conn.commit();
                return result;
            } catch (Exception ex) {
                try {
                    conn.rollback();
                } catch (SQLException rollbackEx) {
                    ex.addSuppressed(rollbackEx);
                }
                throw new IllegalStateException("Database transaction failed", ex);
            } finally {
                try {
                    conn.setAutoCommit(prevAuto);
                } catch (SQLException ignored) {
                }
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Unable to open SQLite connection", ex);
        }
    }

    private void initialize() {
        try {
            Path parent = dbPath.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to create database directory for " + dbPath, ex);
        }

        try (Connection conn = getConnection(); Statement st = conn.createStatement()) {
            st.execute("""
                    CREATE TABLE IF NOT EXISTS schema_migrations (
                        version INTEGER PRIMARY KEY,
                        description TEXT NOT NULL,
                        applied_at INTEGER NOT NULL
                    )
                    """);
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed to initialize schema_migrations table", ex);
        }

        List<Migration> migrations = List.of(
                new Migration(1, "Initial RestoreX Pro catalog schema", "/db/V1__init.sql")
        );

        for (Migration migration : migrations) {
            if (!isMigrationApplied(migration.version())) {
                applyMigration(migration);
            }
        }
    }

    private boolean isMigrationApplied(int version) {
        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement("SELECT 1 FROM schema_migrations WHERE version = ?")) {
            ps.setInt(1, version);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed checking migration version " + version, ex);
        }
    }

    private void applyMigration(Migration migration) {
        String sql = loadResourceSql(migration.resourcePath());
        runInTransaction(conn -> {
            String[] statements = sql.split(";\\s*(?:\\r?\\n|$)");
            try (Statement st = conn.createStatement()) {
                for (String stmt : statements) {
                    String trimmed = stmt.trim();
                    if (!trimmed.isEmpty()) {
                        st.execute(trimmed);
                    }
                }
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO schema_migrations(version, description, applied_at) VALUES (?, ?, ?)")) {
                ps.setInt(1, migration.version());
                ps.setString(2, migration.description());
                ps.setLong(3, System.currentTimeMillis());
                ps.executeUpdate();
            }
        });
        LOG.info("Applied SQLite migration V{}: {}", migration.version(), migration.description());
    }

    private String loadResourceSql(String resourcePath) {
        try (InputStream is = DatabaseManager.class.getResourceAsStream(resourcePath)) {
            if (is == null) {
                throw new IllegalStateException("Missing migration script: " + resourcePath);
            }
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                return reader.lines().collect(Collectors.joining("\n"));
            }
        } catch (IOException ex) {
            throw new IllegalStateException("Failed reading migration script " + resourcePath, ex);
        }
    }

    public boolean checkIntegrity() {
        try (Connection conn = getConnection();
             Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("PRAGMA integrity_check;")) {
            return rs.next() && "ok".equalsIgnoreCase(rs.getString(1));
        } catch (SQLException ex) {
            LOG.error("SQLite integrity check failed", ex);
            return false;
        }
    }

    @FunctionalInterface
    public interface SqlConsumer<T> {
        void accept(T value) throws Exception;
    }

    @FunctionalInterface
    public interface SqlFunction<T, R> {
        R apply(T value) throws Exception;
    }

    private record Migration(int version, String description, String resourcePath) {
    }
}
