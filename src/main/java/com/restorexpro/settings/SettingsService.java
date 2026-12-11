package com.restorexpro.settings;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import com.restorexpro.database.SettingsRepository;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Loads, updates, and applies persistent application settings.
 */
public class SettingsService {

    private final SettingsRepository repository;
    private AppSettings current;

    public SettingsService(SettingsRepository repository) {
        this.repository = repository;
        this.current = load();
        applyLoggingLevel(this.current.getLogLevel());
        ensureTempDir(this.current.getTempDirectory());
    }

    public synchronized AppSettings getSettings() {
        return current;
    }

    public synchronized AppSettings load() {
        Map<String, String> map = repository.findAll();
        AppSettings s = new AppSettings();
        if (map.containsKey("defaultBackupDirectory")) {
            s.setDefaultBackupDirectory(map.get("defaultBackupDirectory"));
        }
        if (map.containsKey("defaultCompressionLevel")) {
            s.setDefaultCompressionLevel(parseInt(map.get("defaultCompressionLevel"), 6));
        }
        if (map.containsKey("defaultCompressionEnabled")) {
            s.setDefaultCompressionEnabled(Boolean.parseBoolean(map.get("defaultCompressionEnabled")));
        }
        if (map.containsKey("defaultEncryptionEnabled")) {
            s.setDefaultEncryptionEnabled(Boolean.parseBoolean(map.get("defaultEncryptionEnabled")));
        }
        if (map.containsKey("defaultRetentionKeepLatest")) {
            s.setDefaultRetentionKeepLatest(parseInt(map.get("defaultRetentionKeepLatest"), 5));
        }
        if (map.containsKey("defaultRetentionDailyDays")) {
            s.setDefaultRetentionDailyDays(parseInt(map.get("defaultRetentionDailyDays"), 7));
        }
        if (map.containsKey("defaultRetentionWeeklyDays")) {
            s.setDefaultRetentionWeeklyDays(parseInt(map.get("defaultRetentionWeeklyDays"), 28));
        }
        if (map.containsKey("defaultRetentionMonthlyDays")) {
            s.setDefaultRetentionMonthlyDays(parseInt(map.get("defaultRetentionMonthlyDays"), 180));
        }
        if (map.containsKey("notificationsEnabled")) {
            s.setNotificationsEnabled(Boolean.parseBoolean(map.get("notificationsEnabled")));
        }
        if (map.containsKey("notifyOnSuccess")) {
            s.setNotifyOnSuccess(Boolean.parseBoolean(map.get("notifyOnSuccess")));
        }
        if (map.containsKey("notifyOnWarningsAndErrors")) {
            s.setNotifyOnWarningsAndErrors(Boolean.parseBoolean(map.get("notifyOnWarningsAndErrors")));
        }
        if (map.containsKey("schedulerEnabled")) {
            s.setSchedulerEnabled(Boolean.parseBoolean(map.get("schedulerEnabled")));
        }
        if (map.containsKey("verifyAfterBackup")) {
            s.setVerifyAfterBackup(Boolean.parseBoolean(map.get("verifyAfterBackup")));
        }
        if (map.containsKey("themeMode")) {
            try {
                s.setThemeMode(AppSettings.ThemeMode.valueOf(map.get("themeMode")));
            } catch (IllegalArgumentException ignored) {
                s.setThemeMode(AppSettings.ThemeMode.DARK);
            }
        }
        if (map.containsKey("logLevel")) {
            s.setLogLevel(map.get("logLevel"));
        }
        if (map.containsKey("tempDirectory")) {
            s.setTempDirectory(map.get("tempDirectory"));
        }
        if (map.containsKey("maxVersionsPerFile")) {
            s.setMaxVersionsPerFile(parseInt(map.get("maxVersionsPerFile"), 10));
        }
        this.current = s;
        return s;
    }

    public synchronized void save(AppSettings settings) {
        Map<String, String> map = new LinkedHashMap<>();
        map.put("defaultBackupDirectory", settings.getDefaultBackupDirectory());
        map.put("defaultCompressionLevel", String.valueOf(settings.getDefaultCompressionLevel()));
        map.put("defaultCompressionEnabled", String.valueOf(settings.isDefaultCompressionEnabled()));
        map.put("defaultEncryptionEnabled", String.valueOf(settings.isDefaultEncryptionEnabled()));
        map.put("defaultRetentionKeepLatest", String.valueOf(settings.getDefaultRetentionKeepLatest()));
        map.put("defaultRetentionDailyDays", String.valueOf(settings.getDefaultRetentionDailyDays()));
        map.put("defaultRetentionWeeklyDays", String.valueOf(settings.getDefaultRetentionWeeklyDays()));
        map.put("defaultRetentionMonthlyDays", String.valueOf(settings.getDefaultRetentionMonthlyDays()));
        map.put("notificationsEnabled", String.valueOf(settings.isNotificationsEnabled()));
        map.put("notifyOnSuccess", String.valueOf(settings.isNotifyOnSuccess()));
        map.put("notifyOnWarningsAndErrors", String.valueOf(settings.isNotifyOnWarningsAndErrors()));
        map.put("schedulerEnabled", String.valueOf(settings.isSchedulerEnabled()));
        map.put("verifyAfterBackup", String.valueOf(settings.isVerifyAfterBackup()));
        map.put("themeMode", settings.getThemeMode().name());
        map.put("logLevel", settings.getLogLevel());
        map.put("tempDirectory", settings.getTempDirectory());
        map.put("maxVersionsPerFile", String.valueOf(settings.getMaxVersionsPerFile()));
        repository.saveAll(map);
        this.current = settings;
        applyLoggingLevel(settings.getLogLevel());
        ensureTempDir(settings.getTempDirectory());
    }

    private void applyLoggingLevel(String levelName) {
        try {
            if (LoggerFactory.getILoggerFactory() instanceof LoggerContext ctx) {
                ch.qos.logback.classic.Logger root = ctx.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
                root.setLevel(Level.toLevel(levelName, Level.INFO));
            }
        } catch (Exception ignored) {
        }
    }

    private void ensureTempDir(String dir) {
        if (dir == null || dir.isBlank()) {
            return;
        }
        try {
            Files.createDirectories(Path.of(dir));
        } catch (IOException ignored) {
        }
    }

    private int parseInt(String val, int fallback) {
        try {
            return Integer.parseInt(val);
        } catch (Exception ex) {
            return fallback;
        }
    }
}
