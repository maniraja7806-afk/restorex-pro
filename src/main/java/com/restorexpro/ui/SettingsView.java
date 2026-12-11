package com.restorexpro.ui;

import com.restorexpro.app.AppContext;
import com.restorexpro.settings.AppSettings;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Spinner;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/**
 * Persistent application settings editor covering paths, compression, encryption, retention,
 * notifications, scheduler, theme, and logging.
 */
public class SettingsView {

    private final AppContext ctx;
    private final MainController mainController;

    private final TextField defaultBackupDirField = new TextField();
    private final TextField tempDirField = new TextField();
    private final CheckBox defaultCompCheck = new CheckBox("Enable Compression by Default");
    private final Spinner<Integer> defaultCompLevelSpinner = new Spinner<>(0, 9, 6);
    private final CheckBox defaultEncCheck = new CheckBox("Enable Encryption by Default");
    private final CheckBox verifyAfterCheck = new CheckBox("Verify SHA-256 Integrity After Backup");

    private final Spinner<Integer> retLatestSpinner = new Spinner<>(1, 100, 5);
    private final Spinner<Integer> retDailySpinner = new Spinner<>(0, 365, 7);
    private final Spinner<Integer> retWeeklySpinner = new Spinner<>(0, 365, 28);
    private final Spinner<Integer> retMonthlySpinner = new Spinner<>(0, 3650, 180);
    private final Spinner<Integer> maxVersionsSpinner = new Spinner<>(1, 200, 10);

    private final CheckBox notificationsCheck = new CheckBox("Enable Notifications");
    private final CheckBox notifySuccessCheck = new CheckBox("Notify on Backup/Restore Completion");
    private final CheckBox notifyWarnErrCheck = new CheckBox("Notify on Warnings, Conflicts & Errors");
    private final CheckBox schedulerEnabledCheck = new CheckBox("Enable In-App Backup Scheduler");

    private final ComboBox<AppSettings.ThemeMode> themeCombo = new ComboBox<>(
            FXCollections.observableArrayList(AppSettings.ThemeMode.values()));
    private final ComboBox<String> logLevelCombo = new ComboBox<>(
            FXCollections.observableArrayList("TRACE", "DEBUG", "INFO", "WARN", "ERROR"));

    private final ScrollPane root = new ScrollPane();

    public SettingsView(AppContext ctx, MainController mainController) {
        this.ctx = ctx;
        this.mainController = mainController;

        VBox layout = new VBox(14);
        layout.setPadding(new Insets(2));

        Button browseBackupDir = new Button("Browse...");
        browseBackupDir.setOnAction(e -> UiHelpers.chooseDirectory(root.getScene().getWindow(),
                "Default Backup Directory", defaultBackupDirField.getText())
                .ifPresent(p -> defaultBackupDirField.setText(p.toString())));
        Button browseTempDir = new Button("Browse...");
        browseTempDir.setOnAction(e -> UiHelpers.chooseDirectory(root.getScene().getWindow(),
                "Temporary Staging Directory", tempDirField.getText())
                .ifPresent(p -> tempDirField.setText(p.toString())));

        HBox bRow = new HBox(8, defaultBackupDirField, browseBackupDir);
        HBox.setHgrow(defaultBackupDirField, Priority.ALWAYS);
        HBox tRow = new HBox(8, tempDirField, browseTempDir);
        HBox.setHgrow(tempDirField, Priority.ALWAYS);

        GridPane pathsGrid = new GridPane();
        pathsGrid.setHgap(12);
        pathsGrid.setVgap(10);
        pathsGrid.addRow(0, new Label("Default Backup Directory:"), bRow);
        pathsGrid.addRow(1, new Label("Temporary Directory:"), tRow);
        GridPane.setHgrow(bRow, Priority.ALWAYS);
        GridPane.setHgrow(tRow, Priority.ALWAYS);

        GridPane backupPrefGrid = new GridPane();
        backupPrefGrid.setHgap(12);
        backupPrefGrid.setVgap(10);
        backupPrefGrid.addRow(0, defaultCompCheck, new Label("Default Compression Level (0-9):"), defaultCompLevelSpinner);
        backupPrefGrid.addRow(1, defaultEncCheck, verifyAfterCheck);

        GridPane retGrid = new GridPane();
        retGrid.setHgap(12);
        retGrid.setVgap(10);
        retGrid.addRow(0, new Label("Keep Latest N Backups:"), retLatestSpinner, new Label("Daily (days):"), retDailySpinner);
        retGrid.addRow(1, new Label("Weekly (days):"), retWeeklySpinner, new Label("Monthly (days):"), retMonthlySpinner);
        retGrid.addRow(2, new Label("Max Versions Per File:"), maxVersionsSpinner);

        GridPane sysGrid = new GridPane();
        sysGrid.setHgap(12);
        sysGrid.setVgap(10);
        sysGrid.addRow(0, new Label("UI Theme:"), themeCombo, new Label("Log Level:"), logLevelCombo);

        Button saveBtn = new Button("Save Settings");
        saveBtn.getStyleClass().add("primary-button");
        saveBtn.setOnAction(e -> saveSettings());

        Button resetBtn = new Button("Reset to Defaults");
        resetBtn.setOnAction(e -> {
            ctx.getSettingsService().save(new AppSettings());
            refresh();
            mainController.applyTheme(ctx.getSettingsService().getSettings().getThemeMode());
            UiHelpers.showInfo(root.getScene().getWindow(), "Defaults Restored", "Settings reset to factory defaults.");
        });

        layout.getChildren().addAll(
                UiHelpers.createCard("Storage & Temporary Paths", pathsGrid),
                UiHelpers.createCard("Backup, Compression & Verification Defaults", backupPrefGrid),
                UiHelpers.createCard("Retention & Versioning Defaults", retGrid),
                UiHelpers.createCard("Notifications & Scheduler",
                        notificationsCheck, notifySuccessCheck, notifyWarnErrCheck, schedulerEnabledCheck),
                UiHelpers.createCard("Appearance & Logging", sysGrid, new HBox(10, saveBtn, resetBtn))
        );

        this.root.setContent(layout);
        this.root.setFitToWidth(true);
    }

    public Node getView() {
        return root;
    }

    public void refresh() {
        AppSettings s = ctx.getSettingsService().getSettings();
        defaultBackupDirField.setText(s.getDefaultBackupDirectory());
        tempDirField.setText(s.getTempDirectory());
        defaultCompCheck.setSelected(s.isDefaultCompressionEnabled());
        defaultCompLevelSpinner.getValueFactory().setValue(s.getDefaultCompressionLevel());
        defaultEncCheck.setSelected(s.isDefaultEncryptionEnabled());
        verifyAfterCheck.setSelected(s.isVerifyAfterBackup());
        retLatestSpinner.getValueFactory().setValue(s.getDefaultRetentionKeepLatest());
        retDailySpinner.getValueFactory().setValue(s.getDefaultRetentionDailyDays());
        retWeeklySpinner.getValueFactory().setValue(s.getDefaultRetentionWeeklyDays());
        retMonthlySpinner.getValueFactory().setValue(s.getDefaultRetentionMonthlyDays());
        maxVersionsSpinner.getValueFactory().setValue(s.getMaxVersionsPerFile());
        notificationsCheck.setSelected(s.isNotificationsEnabled());
        notifySuccessCheck.setSelected(s.isNotifyOnSuccess());
        notifyWarnErrCheck.setSelected(s.isNotifyOnWarningsAndErrors());
        schedulerEnabledCheck.setSelected(s.isSchedulerEnabled());
        themeCombo.setValue(s.getThemeMode());
        logLevelCombo.setValue(s.getLogLevel());
    }

    private void saveSettings() {
        AppSettings s = new AppSettings();
        s.setDefaultBackupDirectory(defaultBackupDirField.getText().trim());
        s.setTempDirectory(tempDirField.getText().trim());
        s.setDefaultCompressionEnabled(defaultCompCheck.isSelected());
        s.setDefaultCompressionLevel(defaultCompLevelSpinner.getValue());
        s.setDefaultEncryptionEnabled(defaultEncCheck.isSelected());
        s.setVerifyAfterBackup(verifyAfterCheck.isSelected());
        s.setDefaultRetentionKeepLatest(retLatestSpinner.getValue());
        s.setDefaultRetentionDailyDays(retDailySpinner.getValue());
        s.setDefaultRetentionWeeklyDays(retWeeklySpinner.getValue());
        s.setDefaultRetentionMonthlyDays(retMonthlySpinner.getValue());
        s.setMaxVersionsPerFile(maxVersionsSpinner.getValue());
        s.setNotificationsEnabled(notificationsCheck.isSelected());
        s.setNotifyOnSuccess(notifySuccessCheck.isSelected());
        s.setNotifyOnWarningsAndErrors(notifyWarnErrCheck.isSelected());
        s.setSchedulerEnabled(schedulerEnabledCheck.isSelected());
        s.setThemeMode(themeCombo.getValue());
        s.setLogLevel(logLevelCombo.getValue());

        ctx.getSettingsService().save(s);
        mainController.applyTheme(s.getThemeMode());
        UiHelpers.showInfo(root.getScene().getWindow(), "Settings Saved", "Application preferences saved to SQLite.");
    }
}
