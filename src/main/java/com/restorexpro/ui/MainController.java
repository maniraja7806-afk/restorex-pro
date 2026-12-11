package com.restorexpro.ui;

import com.restorexpro.app.AppContext;
import com.restorexpro.backup.BackupProgress;
import com.restorexpro.settings.AppSettings;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.layout.StackPane;

import java.util.List;

/**
 * Primary JavaFX shell controller managing sidebar navigation, themes, shortcuts, and view state.
 */
public class MainController {

    @FXML private Button navOverview;
    @FXML private Button navBackup;
    @FXML private Button navRestore;
    @FXML private Button navSync;
    @FXML private Button navHistory;
    @FXML private Button navDestinations;
    @FXML private Button navIntegrity;
    @FXML private Button navScheduler;
    @FXML private Button navReports;
    @FXML private Button navSettings;
    @FXML private Button themeToggleButton;
    @FXML private Button notificationsBtn;
    @FXML private Label sidebarStatusLabel;
    @FXML private Label pageTitleLabel;
    @FXML private Label pageSubtitleLabel;
    @FXML private StackPane contentHost;

    private AppContext ctx;
    private Scene scene;

    private OverviewView overviewView;
    private BackupCenterView backupCenterView;
    private RestoreCenterView restoreCenterView;
    private SyncView syncView;
    private HistoryView historyView;
    private DestinationsView destinationsView;
    private IntegrityView integrityView;
    private SchedulerView schedulerView;
    private ReportsView reportsView;
    private SettingsView settingsView;

    private Runnable currentRefresher;

    public void init(AppContext ctx, Scene scene) {
        this.ctx = ctx;
        this.scene = scene;

        this.overviewView = new OverviewView(ctx, this);
        this.backupCenterView = new BackupCenterView(ctx, this, this::handleLiveProgress);
        this.restoreCenterView = new RestoreCenterView(ctx, this);
        this.syncView = new SyncView(ctx, this);
        this.historyView = new HistoryView(ctx, this);
        this.destinationsView = new DestinationsView(ctx, this);
        this.integrityView = new IntegrityView(ctx, this);
        this.schedulerView = new SchedulerView(ctx);
        this.reportsView = new ReportsView(ctx);
        this.settingsView = new SettingsView(ctx, this);

        ctx.getNotificationService().addListener(n -> Platform.runLater(this::updateAlertBadge));
        ctx.getSchedulerService().setOnScheduleExecuted(s -> Platform.runLater(this::refreshAllBackgroundAware));

        applyTheme(ctx.getSettingsService().getSettings().getThemeMode());
        registerShortcuts(scene);
        updateAlertBadge();
        showOverview();
    }

    private void handleLiveProgress(BackupProgress p) {
        if (overviewView != null) {
            overviewView.updateLiveProgress(p);
        }
        sidebarStatusLabel.setText(p.jobName() + ": " + p.status().name()
                + " (" + Math.round(p.getFraction() * 100) + "%)");
    }

    public void refreshAllBackgroundAware() {
        updateAlertBadge();
        if (currentRefresher != null) {
            currentRefresher.run();
        }
    }

    public void updateAlertBadge() {
        int unread = ctx.getNotificationService().countUnread();
        notificationsBtn.setText("Alerts (" + unread + ")");
    }

    @FXML
    public void showOverview() {
        switchView(navOverview, "Overview", "Protection summary, storage telemetry, and recent operations",
                overviewView.getView(), overviewView::refresh);
    }

    @FXML
    public void showBackupCenter() {
        switchView(navBackup, "Backup Center", "Configure jobs, preview files, encrypt, compress, and run live backups",
                backupCenterView.getView(), backupCenterView::refresh);
    }

    @FXML
    public void showRestoreCenter() {
        switchView(navRestore, "Restore Center", "Point-in-time file restoration, conflict handling, and version history",
                restoreCenterView.getView(), restoreCenterView::refresh);
    }

    @FXML
    public void showSync() {
        switchView(navSync, "File Synchronization", "One-way, two-way, mirror, and dry-run folder synchronization",
                syncView.getView(), syncView::refresh);
    }

    @FXML
    public void showHistory() {
        switchView(navHistory, "Backup History & Alerts", "Search sessions, inspect archives, and manage notifications",
                historyView.getView(), historyView::refresh);
    }

    @FXML
    public void showDestinations() {
        switchView(navDestinations, "Storage Destinations", "Manage drives/shares, availability checks, storage analysis, and retention",
                destinationsView.getView(), destinationsView::refresh);
    }

    @FXML
    public void showIntegrity() {
        switchView(navIntegrity, "Integrity Checker", "Verify backup archives with SHA-256 and compare against live sources",
                integrityView.getView(), integrityView::refresh);
    }

    @FXML
    public void showScheduler() {
        switchView(navScheduler, "Scheduler", "Configure automated backup schedules, missed-job recovery, and Windows Task Scheduler",
                schedulerView.getView(), schedulerView::refresh);
    }

    @FXML
    public void showReports() {
        switchView(navReports, "Reports", "Generate and export CSV, JSON, and PDF operational reports",
                reportsView.getView(), reportsView::refresh);
    }

    @FXML
    public void showSettings() {
        switchView(navSettings, "Settings", "Paths, compression, encryption, retention, notifications, and theme preferences",
                settingsView.getView(), settingsView::refresh);
    }

    @FXML
    public void showAlertsDialog() {
        showHistory();
        historyView.selectNotificationsTab();
    }

    @FXML
    public void refreshCurrentView() {
        refreshAllBackgroundAware();
    }

    @FXML
    public void toggleTheme() {
        AppSettings s = ctx.getSettingsService().getSettings();
        AppSettings.ThemeMode next = s.getThemeMode() == AppSettings.ThemeMode.DARK
                ? AppSettings.ThemeMode.LIGHT
                : AppSettings.ThemeMode.DARK;
        s.setThemeMode(next);
        ctx.getSettingsService().save(s);
        applyTheme(next);
        if (settingsView != null) {
            settingsView.refresh();
        }
    }

    public void applyTheme(AppSettings.ThemeMode mode) {
        if (scene == null) {
            return;
        }
        String cssPath = mode == AppSettings.ThemeMode.LIGHT
                ? "/styles/light-theme.css"
                : "/styles/dark-theme.css";
        String url = getClass().getResource(cssPath).toExternalForm();
        scene.getStylesheets().setAll(url);
        themeToggleButton.setText(mode == AppSettings.ThemeMode.DARK ? "Light Theme" : "Dark Theme");
    }

    private void switchView(Button activeButton, String title, String subtitle, Node view, Runnable refresher) {
        List<Button> allButtons = List.of(
                navOverview, navBackup, navRestore, navSync, navHistory,
                navDestinations, navIntegrity, navScheduler, navReports, navSettings);
        for (Button b : allButtons) {
            b.getStyleClass().remove("nav-button-active");
        }
        activeButton.getStyleClass().add("nav-button-active");

        pageTitleLabel.setText(title);
        pageSubtitleLabel.setText(subtitle);
        contentHost.getChildren().setAll(view);
        this.currentRefresher = refresher;
        if (refresher != null) {
            refresher.run();
        }
    }

    private void registerShortcuts(Scene scene) {
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.DIGIT1, KeyCombination.CONTROL_DOWN), this::showOverview);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.DIGIT2, KeyCombination.CONTROL_DOWN), this::showBackupCenter);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.DIGIT3, KeyCombination.CONTROL_DOWN), this::showRestoreCenter);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.DIGIT4, KeyCombination.CONTROL_DOWN), this::showSync);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.DIGIT5, KeyCombination.CONTROL_DOWN), this::showHistory);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.DIGIT6, KeyCombination.CONTROL_DOWN), this::showDestinations);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.DIGIT7, KeyCombination.CONTROL_DOWN), this::showIntegrity);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.DIGIT8, KeyCombination.CONTROL_DOWN), this::showScheduler);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.DIGIT9, KeyCombination.CONTROL_DOWN), this::showReports);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.DIGIT0, KeyCombination.CONTROL_DOWN), this::showSettings);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.T, KeyCombination.CONTROL_DOWN), this::toggleTheme);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.F5), this::refreshCurrentView);
    }
}
