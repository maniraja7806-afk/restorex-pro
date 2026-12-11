package com.restorexpro.app;

import com.restorexpro.backup.BackupEngine;
import com.restorexpro.compression.ArchiveManager;
import com.restorexpro.database.BackupJobRepository;
import com.restorexpro.database.BackupSessionRepository;
import com.restorexpro.database.DatabaseManager;
import com.restorexpro.database.DestinationRepository;
import com.restorexpro.database.FileMetadataRepository;
import com.restorexpro.database.FileVersionRepository;
import com.restorexpro.database.IntegrityReportRepository;
import com.restorexpro.database.NotificationRepository;
import com.restorexpro.database.RestoreHistoryRepository;
import com.restorexpro.database.ScheduleRepository;
import com.restorexpro.database.SettingsRepository;
import com.restorexpro.database.SyncHistoryRepository;
import com.restorexpro.encryption.EncryptionService;
import com.restorexpro.integrity.IntegrityChecker;
import com.restorexpro.notifications.NotificationService;
import com.restorexpro.reports.ReportService;
import com.restorexpro.restore.RestoreEngine;
import com.restorexpro.retention.RetentionService;
import com.restorexpro.scheduler.SchedulerService;
import com.restorexpro.settings.SettingsService;
import com.restorexpro.storage.StorageDestinationService;
import com.restorexpro.sync.SyncEngine;
import com.restorexpro.versioning.VersionHistoryService;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Dependency wiring root for RestoreX Pro services, repositories, and background workers.
 */
public class AppContext implements AutoCloseable {

    private final DatabaseManager databaseManager;
    private final SettingsRepository settingsRepository;
    private final SettingsService settingsService;
    private final NotificationRepository notificationRepository;
    private final NotificationService notificationService;
    private final DestinationRepository destinationRepository;
    private final BackupJobRepository jobRepository;
    private final BackupSessionRepository sessionRepository;
    private final FileMetadataRepository fileMetadataRepository;
    private final FileVersionRepository fileVersionRepository;
    private final ScheduleRepository scheduleRepository;
    private final RestoreHistoryRepository restoreHistoryRepository;
    private final SyncHistoryRepository syncHistoryRepository;
    private final IntegrityReportRepository integrityReportRepository;

    private final ArchiveManager archiveManager;
    private final EncryptionService encryptionService;
    private final StorageDestinationService destinationService;
    private final IntegrityChecker integrityChecker;
    private final BackupEngine backupEngine;
    private final RestoreEngine restoreEngine;
    private final VersionHistoryService versionHistoryService;
    private final SyncEngine syncEngine;
    private final RetentionService retentionService;
    private final SchedulerService schedulerService;
    private final ReportService reportService;

    private final ExecutorService backgroundExecutor = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "restorex-worker");
        t.setDaemon(true);
        return t;
    });

    public AppContext() {
        this(Paths.get(System.getProperty("user.home"), ".restorexpro", "restorexpro.db"));
    }

    public AppContext(Path dbPath) {
        this(dbPath, null);
    }

    public AppContext(Path dbPath, Path tempDirOverride) {
        this.databaseManager = new DatabaseManager(dbPath);
        this.settingsRepository = new SettingsRepository(databaseManager);
        this.settingsService = new SettingsService(settingsRepository);
        this.notificationRepository = new NotificationRepository(databaseManager);
        this.notificationService = new NotificationService(notificationRepository, settingsService);
        this.destinationRepository = new DestinationRepository(databaseManager);
        this.jobRepository = new BackupJobRepository(databaseManager);
        this.sessionRepository = new BackupSessionRepository(databaseManager);
        this.fileMetadataRepository = new FileMetadataRepository(databaseManager);
        this.fileVersionRepository = new FileVersionRepository(databaseManager);
        this.scheduleRepository = new ScheduleRepository(databaseManager);
        this.restoreHistoryRepository = new RestoreHistoryRepository(databaseManager);
        this.syncHistoryRepository = new SyncHistoryRepository(databaseManager);
        this.integrityReportRepository = new IntegrityReportRepository(databaseManager);

        Path tempDir = tempDirOverride != null
                ? tempDirOverride
                : Path.of(settingsService.getSettings().getTempDirectory());
        this.archiveManager = new ArchiveManager();
        this.encryptionService = new EncryptionService();
        this.destinationService = new StorageDestinationService(
                destinationRepository, sessionRepository, fileMetadataRepository, notificationService);
        this.integrityChecker = new IntegrityChecker(
                archiveManager, encryptionService, fileMetadataRepository, sessionRepository,
                integrityReportRepository, notificationService, tempDir);
        this.backupEngine = new BackupEngine(
                databaseManager, jobRepository, sessionRepository, fileMetadataRepository, fileVersionRepository,
                destinationService, archiveManager, encryptionService, integrityChecker, notificationService, tempDir);
        this.restoreEngine = new RestoreEngine(
                sessionRepository, fileMetadataRepository, restoreHistoryRepository,
                archiveManager, encryptionService, notificationService, tempDir);
        this.versionHistoryService = new VersionHistoryService(fileVersionRepository, settingsService);
        this.syncEngine = new SyncEngine(syncHistoryRepository, notificationService);
        this.retentionService = new RetentionService(sessionRepository);
        this.schedulerService = new SchedulerService(
                scheduleRepository, jobRepository, backupEngine, notificationService, settingsService);
        this.reportService = new ReportService(
                jobRepository, sessionRepository, destinationService,
                integrityReportRepository, restoreHistoryRepository, syncHistoryRepository);
    }

    public DatabaseManager getDatabaseManager() {
        return databaseManager;
    }

    public SettingsService getSettingsService() {
        return settingsService;
    }

    public NotificationService getNotificationService() {
        return notificationService;
    }

    public DestinationRepository getDestinationRepository() {
        return destinationRepository;
    }

    public BackupJobRepository getJobRepository() {
        return jobRepository;
    }

    public BackupSessionRepository getSessionRepository() {
        return sessionRepository;
    }

    public FileMetadataRepository getFileMetadataRepository() {
        return fileMetadataRepository;
    }

    public FileVersionRepository getFileVersionRepository() {
        return fileVersionRepository;
    }

    public ScheduleRepository getScheduleRepository() {
        return scheduleRepository;
    }

    public RestoreHistoryRepository getRestoreHistoryRepository() {
        return restoreHistoryRepository;
    }

    public SyncHistoryRepository getSyncHistoryRepository() {
        return syncHistoryRepository;
    }

    public IntegrityReportRepository getIntegrityReportRepository() {
        return integrityReportRepository;
    }

    public ArchiveManager getArchiveManager() {
        return archiveManager;
    }

    public EncryptionService getEncryptionService() {
        return encryptionService;
    }

    public StorageDestinationService getDestinationService() {
        return destinationService;
    }

    public IntegrityChecker getIntegrityChecker() {
        return integrityChecker;
    }

    public BackupEngine getBackupEngine() {
        return backupEngine;
    }

    public RestoreEngine getRestoreEngine() {
        return restoreEngine;
    }

    public VersionHistoryService getVersionHistoryService() {
        return versionHistoryService;
    }

    public SyncEngine getSyncEngine() {
        return syncEngine;
    }

    public RetentionService getRetentionService() {
        return retentionService;
    }

    public SchedulerService getSchedulerService() {
        return schedulerService;
    }

    public ReportService getReportService() {
        return reportService;
    }

    public ExecutorService getBackgroundExecutor() {
        return backgroundExecutor;
    }

    @Override
    public void close() {
        schedulerService.shutdown();
        backgroundExecutor.shutdownNow();
    }
}
