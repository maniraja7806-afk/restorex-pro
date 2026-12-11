package com.restorexpro.ui;

import com.restorexpro.app.AppContext;
import com.restorexpro.backup.BackupEngine;
import com.restorexpro.backup.BackupExecutionHandle;
import com.restorexpro.backup.BackupJob;
import com.restorexpro.backup.BackupProgress;
import com.restorexpro.backup.BackupSession;
import com.restorexpro.backup.BackupSessionStatus;
import com.restorexpro.backup.BackupType;
import com.restorexpro.encryption.EncryptionService;
import com.restorexpro.retention.RetentionPolicy;
import com.restorexpro.retention.RetentionService;
import com.restorexpro.storage.StorageDestination;
import com.restorexpro.storage.StorageDestinationService;
import com.restorexpro.utils.FormatUtils;
import javafx.application.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.MenuItem;
import javafx.scene.control.PasswordField;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Slider;
import javafx.scene.control.Spinner;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Full backup job designer, file previewer, size estimator, and live Pause/Resume/Cancel execution center.
 */
public class BackupCenterView {

    private final AppContext ctx;
    private final MainController mainController;
    private final Consumer<BackupProgress> progressListener;

    private final ListView<BackupJob> jobsList = new ListView<>();
    private final TextField jobSearchField = new TextField();
    private final TextField jobNameField = new TextField();
    private final ListView<String> sourceFoldersList = new ListView<>();
    private final ComboBox<String> destinationCombo = new ComboBox<>();
    private final Label destinationValidationLabel = new Label("Destination not checked yet.");
    private final ComboBox<BackupType> backupTypeCombo = new ComboBox<>(FXCollections.observableArrayList(BackupType.values()));
    private final TextField includePatternsField = new TextField();
    private final TextField excludePatternsField = new TextField();
    private final CheckBox compressionCheck = new CheckBox("Enable ZIP Compression");
    private final Slider compressionLevelSlider = new Slider(0, 9, 6);
    private final Label compressionLevelLabel = new Label("Level 6");
    private final CheckBox encryptionCheck = new CheckBox("Enable AES-256-GCM Encryption");
    private final PasswordField encryptionPasswordField = new PasswordField();
    private final PasswordField encryptionConfirmField = new PasswordField();
    private final Label encryptionWarningLabel = new Label(
            "WARNING: Passwords are NEVER stored. If you lose your encryption password, encrypted backups cannot be recovered.");
    private final CheckBox verifyAfterCheck = new CheckBox("Verify SHA-256 Integrity After Backup");

    private final Spinner<Integer> keepLatestSpinner = new Spinner<>(1, 100, 5);
    private final Spinner<Integer> keepDailySpinner = new Spinner<>(0, 365, 7);
    private final Spinner<Integer> keepWeeklySpinner = new Spinner<>(0, 365, 28);
    private final Spinner<Integer> keepMonthlySpinner = new Spinner<>(0, 3650, 180);

    private final TableView<BackupEngine.CandidateFile> previewTable = new TableView<>();
    private final Label estimateSummaryLabel = new Label("Click 'Preview & Estimate' to inspect included files.");

    private final ProgressBar progressBar = new ProgressBar(0);
    private final Label runStatusLabel = new Label("Idle");
    private final Label runStatsLabel = new Label("Processed: 0 | Skipped: 0 | Failed: 0 | Speed: 0 B/s");
    private final Label runSummaryLabel = new Label("");

    private final Button startBtn = new Button("Start Backup Now");
    private final Button pauseResumeBtn = new Button("Pause");
    private final Button cancelBtn = new Button("Cancel");

    private BackupJob editingJob;
    private volatile BackupExecutionHandle activeHandle;
    private final SplitPane root = new SplitPane();

    public BackupCenterView(AppContext ctx, MainController mainController, Consumer<BackupProgress> progressListener) {
        this.ctx = ctx;
        this.mainController = mainController;
        this.progressListener = progressListener;

        buildLayout();
        setupNewJob();
    }

    private void buildLayout() {
        // Left Panel: Saved Backup Jobs
        jobSearchField.setPromptText("Search jobs...");
        jobSearchField.textProperty().addListener((obs, o, n) -> filterJobs());

        Button newJobBtn = new Button("+ New Job");
        newJobBtn.getStyleClass().add("primary-button");
        newJobBtn.setOnAction(e -> setupNewJob());

        Button deleteJobBtn = new Button("Delete");
        deleteJobBtn.getStyleClass().add("danger-button");
        deleteJobBtn.setOnAction(e -> deleteSelectedJob());

        ContextMenu jobMenu = new ContextMenu();
        MenuItem runMenu = new MenuItem("Run Selected Job");
        runMenu.setOnAction(e -> startBackup());
        MenuItem previewCleanupMenu = new MenuItem("Preview Retention Cleanup");
        previewCleanupMenu.setOnAction(e -> runRetentionPreview());
        MenuItem deleteMenu = new MenuItem("Delete Job");
        deleteMenu.setOnAction(e -> deleteSelectedJob());
        jobMenu.getItems().addAll(runMenu, previewCleanupMenu, deleteMenu);
        jobsList.setContextMenu(jobMenu);

        jobsList.getSelectionModel().selectedItemProperty().addListener((obs, o, n) -> {
            if (n != null) {
                loadJobIntoForm(n);
            }
        });

        VBox leftPane = UiHelpers.createCard("Backup Jobs",
                jobSearchField,
                new HBox(8, newJobBtn, deleteJobBtn),
                jobsList);
        VBox.setVgrow(jobsList, Priority.ALWAYS);
        leftPane.setPrefWidth(275);
        leftPane.setMinWidth(240);

        // Right Panel: Scrollable Job Configuration + Preview + Live Execution
        VBox formContent = new VBox(14);
        formContent.setPadding(new Insets(4));

        // Basic Details
        jobNameField.setPromptText("e.g., Daily Documents & Code");
        backupTypeCombo.setValue(BackupType.FULL);

        sourceFoldersList.setPrefHeight(105);
        Button addSourceBtn = new Button("+ Add Source Folder");
        addSourceBtn.setOnAction(e -> UiHelpers.chooseDirectory(root.getScene().getWindow(), "Select Source Folder", null)
                .ifPresent(p -> {
                    String s = p.toString();
                    if (!sourceFoldersList.getItems().contains(s)) {
                        sourceFoldersList.getItems().add(s);
                    }
                }));
        Button removeSourceBtn = new Button("Remove Selected");
        removeSourceBtn.setOnAction(e -> {
            String sel = sourceFoldersList.getSelectionModel().getSelectedItem();
            if (sel != null) {
                sourceFoldersList.getItems().remove(sel);
            }
        });

        destinationCombo.setEditable(true);
        destinationCombo.setMaxWidth(Double.MAX_VALUE);
        destinationCombo.valueProperty().addListener((obs, o, n) -> validateDestinationUi());
        Button browseDestBtn = new Button("Browse...");
        browseDestBtn.setOnAction(e -> UiHelpers.chooseDirectory(
                root.getScene().getWindow(), "Select Backup Destination", destinationCombo.getValue())
                .ifPresent(p -> {
                    destinationCombo.setValue(p.toString());
                    validateDestinationUi();
                }));
        HBox destRow = new HBox(8, destinationCombo, browseDestBtn);
        HBox.setHgrow(destinationCombo, Priority.ALWAYS);
        destinationValidationLabel.getStyleClass().add("muted-label");

        includePatternsField.setPromptText("Optional globs, e.g. *.docx, *.pdf (blank = all)");
        excludePatternsField.setPromptText("e.g. *.tmp, *.log, node_modules/**");

        GridPane basicGrid = new GridPane();
        basicGrid.setHgap(12);
        basicGrid.setVgap(10);
        basicGrid.addRow(0, new Label("Job Name:"), jobNameField);
        basicGrid.addRow(1, new Label("Backup Type:"), backupTypeCombo);
        basicGrid.addRow(2, new Label("Destination:"), destRow);
        basicGrid.addRow(3, new Label(""), destinationValidationLabel);
        basicGrid.addRow(4, new Label("Include Patterns:"), includePatternsField);
        basicGrid.addRow(5, new Label("Exclude Patterns:"), excludePatternsField);
        GridPane.setHgrow(jobNameField, Priority.ALWAYS);
        GridPane.setHgrow(destRow, Priority.ALWAYS);

        VBox basicCard = UiHelpers.createCard("Job Configuration & Source Selection",
                basicGrid,
                new Label("Source Folders (Multiple Supported):"),
                sourceFoldersList,
                new HBox(8, addSourceBtn, removeSourceBtn));

        // Compression, Encryption & Retention
        compressionCheck.setSelected(true);
        compressionLevelSlider.setMajorTickUnit(1);
        compressionLevelSlider.setMinorTickCount(0);
        compressionLevelSlider.setSnapToTicks(true);
        compressionLevelSlider.setShowTickMarks(true);
        compressionLevelSlider.valueProperty().addListener((obs, o, n) ->
                compressionLevelLabel.setText("Level " + n.intValue() + (n.intValue() == 0 ? " (Store)" : n.intValue() >= 8 ? " (Max)" : "")));
        HBox compRow = new HBox(12, compressionCheck, compressionLevelSlider, compressionLevelLabel);
        HBox.setHgrow(compressionLevelSlider, Priority.ALWAYS);

        encryptionWarningLabel.getStyleClass().add("warning-banner");
        encryptionWarningLabel.setWrapText(true);
        encryptionPasswordField.setPromptText("Encryption password");
        encryptionConfirmField.setPromptText("Confirm password");
        encryptionPasswordField.disableProperty().bind(encryptionCheck.selectedProperty().not());
        encryptionConfirmField.disableProperty().bind(encryptionCheck.selectedProperty().not());
        verifyAfterCheck.setSelected(true);

        HBox encRow = new HBox(10, encryptionCheck, encryptionPasswordField, encryptionConfirmField);
        HBox.setHgrow(encryptionPasswordField, Priority.ALWAYS);
        HBox.setHgrow(encryptionConfirmField, Priority.ALWAYS);

        GridPane retGrid = new GridPane();
        retGrid.setHgap(12);
        retGrid.setVgap(8);
        retGrid.addRow(0, new Label("Keep Latest N:"), keepLatestSpinner, new Label("Daily (days):"), keepDailySpinner);
        retGrid.addRow(1, new Label("Weekly (days):"), keepWeeklySpinner, new Label("Monthly (days):"), keepMonthlySpinner);

        Button saveJobBtn = new Button("Save Backup Job");
        saveJobBtn.getStyleClass().add("success-button");
        saveJobBtn.setOnAction(e -> saveCurrentJob(true));

        Button previewBtn = new Button("Preview & Estimate Size");
        previewBtn.setOnAction(e -> previewBackupFiles());

        VBox optionsCard = UiHelpers.createCard("Compression, Encryption & Retention",
                compRow, encRow, encryptionWarningLabel, verifyAfterCheck,
                new Label("Retention Policy:"), retGrid,
                new HBox(10, saveJobBtn, previewBtn));

        // File Preview Table
        previewTable.setPrefHeight(170);
        previewTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        TableColumn<BackupEngine.CandidateFile, String> pPath = new TableColumn<>("Relative Path");
        pPath.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().entryPath()));
        TableColumn<BackupEngine.CandidateFile, String> pSize = new TableColumn<>("Size");
        pSize.setCellValueFactory(c -> new SimpleStringProperty(FormatUtils.formatBytes(c.getValue().size())));
        TableColumn<BackupEngine.CandidateFile, String> pMod = new TableColumn<>("Modified");
        pMod.setCellValueFactory(c -> new SimpleStringProperty(FormatUtils.formatTimestamp(c.getValue().lastModifiedMs())));
        previewTable.getColumns().addAll(pPath, pSize, pMod);

        VBox previewCard = UiHelpers.createCard("Selected Files Preview", estimateSummaryLabel, previewTable);

        // Live Execution Card
        progressBar.setMaxWidth(Double.MAX_VALUE);
        progressBar.setPrefHeight(14);
        startBtn.getStyleClass().add("primary-button");
        startBtn.setOnAction(e -> startBackup());
        pauseResumeBtn.setDisable(true);
        pauseResumeBtn.setOnAction(e -> togglePauseResume());
        cancelBtn.getStyleClass().add("danger-button");
        cancelBtn.setDisable(true);
        cancelBtn.setOnAction(e -> cancelBackup());
        runSummaryLabel.setWrapText(true);

        VBox execCard = UiHelpers.createCard("Live Backup Execution",
                new HBox(10, startBtn, pauseResumeBtn, cancelBtn),
                progressBar,
                runStatusLabel,
                runStatsLabel,
                runSummaryLabel);

        formContent.getChildren().addAll(basicCard, optionsCard, previewCard, execCard);
        ScrollPane rightScroll = new ScrollPane(formContent);
        rightScroll.setFitToWidth(true);

        root.getItems().addAll(leftPane, rightScroll);
        root.setDividerPositions(0.24);
    }

    public Node getView() {
        return root;
    }

    public void refresh() {
        filterJobs();
        List<StorageDestination> dests = ctx.getDestinationService().listAllAndRefresh();
        String current = destinationCombo.getValue();
        List<String> paths = new ArrayList<>();
        paths.add(ctx.getSettingsService().getSettings().getDefaultBackupDirectory());
        for (StorageDestination d : dests) {
            if (!paths.contains(d.getPath())) {
                paths.add(d.getPath());
            }
        }
        destinationCombo.setItems(FXCollections.observableArrayList(paths));
        if (current != null && !current.isBlank()) {
            destinationCombo.setValue(current);
        } else if (!paths.isEmpty()) {
            destinationCombo.setValue(paths.get(0));
        }
        validateDestinationUi();
    }

    private void filterJobs() {
        String q = jobSearchField.getText() == null ? "" : jobSearchField.getText().trim().toLowerCase();
        List<BackupJob> jobs = ctx.getJobRepository().findAll().stream()
                .filter(j -> q.isEmpty() || j.getName().toLowerCase().contains(q))
                .toList();
        jobsList.setItems(FXCollections.observableArrayList(jobs));
    }

    private void setupNewJob() {
        editingJob = new BackupJob();
        var s = ctx.getSettingsService().getSettings();
        jobNameField.setText("");
        sourceFoldersList.getItems().clear();
        destinationCombo.setValue(s.getDefaultBackupDirectory());
        backupTypeCombo.setValue(BackupType.FULL);
        includePatternsField.setText("");
        excludePatternsField.setText("*.tmp, *.bak");
        compressionCheck.setSelected(s.isDefaultCompressionEnabled());
        compressionLevelSlider.setValue(s.getDefaultCompressionLevel());
        encryptionCheck.setSelected(s.isDefaultEncryptionEnabled());
        encryptionPasswordField.clear();
        encryptionConfirmField.clear();
        verifyAfterCheck.setSelected(s.isVerifyAfterBackup());
        keepLatestSpinner.getValueFactory().setValue(s.getDefaultRetentionKeepLatest());
        keepDailySpinner.getValueFactory().setValue(s.getDefaultRetentionDailyDays());
        keepWeeklySpinner.getValueFactory().setValue(s.getDefaultRetentionWeeklyDays());
        keepMonthlySpinner.getValueFactory().setValue(s.getDefaultRetentionMonthlyDays());
        previewTable.getItems().clear();
        estimateSummaryLabel.setText("Add source folders and click 'Preview & Estimate Size'.");
    }

    private void loadJobIntoForm(BackupJob job) {
        editingJob = job;
        jobNameField.setText(job.getName());
        sourceFoldersList.setItems(FXCollections.observableArrayList(job.getSourcePaths()));
        destinationCombo.setValue(job.getDestinationPath());
        backupTypeCombo.setValue(job.getBackupType());
        includePatternsField.setText(job.getIncludePatterns());
        excludePatternsField.setText(job.getExcludePatterns());
        compressionCheck.setSelected(job.isCompressionEnabled());
        compressionLevelSlider.setValue(job.getCompressionLevel());
        encryptionCheck.setSelected(job.isEncryptionEnabled());
        encryptionPasswordField.clear();
        encryptionConfirmField.clear();
        verifyAfterCheck.setSelected(job.isVerifyAfterBackup());
        RetentionPolicy rp = job.getRetentionPolicy();
        keepLatestSpinner.getValueFactory().setValue(rp.getKeepLatestN());
        keepDailySpinner.getValueFactory().setValue(rp.getKeepDailyForDays());
        keepWeeklySpinner.getValueFactory().setValue(rp.getKeepWeeklyForDays());
        keepMonthlySpinner.getValueFactory().setValue(rp.getKeepMonthlyForDays());
        validateDestinationUi();
    }

    private BackupJob saveCurrentJob(boolean showConfirmation) {
        String name = jobNameField.getText() == null ? "" : jobNameField.getText().trim();
        if (name.isEmpty()) {
            UiHelpers.showWarning(root.getScene().getWindow(), "Validation", "Please enter a Backup Job Name.");
            return null;
        }
        if (sourceFoldersList.getItems().isEmpty()) {
            UiHelpers.showWarning(root.getScene().getWindow(), "Validation", "Please add at least one source folder.");
            return null;
        }
        String destPath = destinationCombo.getValue();
        if (destPath == null || destPath.isBlank()) {
            UiHelpers.showWarning(root.getScene().getWindow(), "Validation", "Please select a destination folder.");
            return null;
        }

        if (encryptionCheck.isSelected()) {
            String pw = encryptionPasswordField.getText();
            String confirm = encryptionConfirmField.getText();
            boolean hasExistingVerifier = editingJob.getEncryptionVerifier() != null && !editingJob.getEncryptionVerifier().isBlank();
            if (!pw.isEmpty() || !hasExistingVerifier) {
                if (pw.length() < 4) {
                    UiHelpers.showWarning(root.getScene().getWindow(), "Encryption Password",
                            "Please enter a password of at least 4 characters and confirm it.");
                    return null;
                }
                if (!pw.equals(confirm)) {
                    UiHelpers.showWarning(root.getScene().getWindow(), "Password Mismatch",
                            "Encryption password and confirmation do not match.");
                    return null;
                }
                EncryptionService.PasswordVerifier pv = ctx.getEncryptionService().createPasswordVerifier(pw.toCharArray());
                editingJob.setEncryptionSalt(pv.saltBase64());
                editingJob.setEncryptionVerifier(pv.verifierBase64());
            }
        }

        editingJob.setName(name);
        editingJob.setSourcePaths(new ArrayList<>(sourceFoldersList.getItems()));
        editingJob.setDestinationPath(destPath.trim());
        editingJob.setBackupType(backupTypeCombo.getValue());
        editingJob.setIncludePatterns(includePatternsField.getText());
        editingJob.setExcludePatterns(excludePatternsField.getText());
        editingJob.setCompressionEnabled(compressionCheck.isSelected());
        editingJob.setCompressionLevel((int) compressionLevelSlider.getValue());
        editingJob.setEncryptionEnabled(encryptionCheck.isSelected());
        editingJob.setVerifyAfterBackup(verifyAfterCheck.isSelected());
        editingJob.setRetentionPolicy(new RetentionPolicy(
                keepLatestSpinner.getValue(),
                keepDailySpinner.getValue(),
                keepWeeklySpinner.getValue(),
                keepMonthlySpinner.getValue(),
                true
        ));

        StorageDestination dest = ctx.getDestinationService().registerOrUpdateDestination(
                Path.of(destPath).getFileName() != null ? Path.of(destPath).getFileName().toString() : destPath,
                Path.of(destPath), null);
        editingJob.setDestinationId(dest.getId());
        ctx.getJobRepository().save(editingJob);
        filterJobs();
        if (showConfirmation) {
            UiHelpers.showInfo(root.getScene().getWindow(), "Saved", "Backup job '" + editingJob.getName() + "' saved.");
        }
        return editingJob;
    }

    private void deleteSelectedJob() {
        BackupJob sel = jobsList.getSelectionModel().getSelectedItem();
        if (sel == null) {
            return;
        }
        if (UiHelpers.confirm(root.getScene().getWindow(), "Delete Backup Job",
                "Delete '" + sel.getName() + "'?",
                "This removes the job configuration and session catalog rows (source files are never deleted).")) {
            ctx.getJobRepository().delete(sel.getId());
            setupNewJob();
            filterJobs();
        }
    }

    private void validateDestinationUi() {
        String dest = destinationCombo.getValue();
        if (dest == null || dest.isBlank()) {
            destinationValidationLabel.setText("No destination selected.");
            return;
        }
        StorageDestinationService.ValidationResult res = ctx.getDestinationService().validateDestination(
                Path.of(dest), 0L, new ArrayList<>(sourceFoldersList.getItems()));
        if (res.valid()) {
            destinationValidationLabel.setText("Online & Writable | Free: " + FormatUtils.formatBytes(res.freeBytes())
                    + " / Total: " + FormatUtils.formatBytes(res.totalBytes()));
        } else {
            destinationValidationLabel.setText("WARNING: " + res.message());
        }
    }

    private void previewBackupFiles() {
        BackupJob job = saveCurrentJob(false);
        if (job == null) {
            return;
        }
        estimateSummaryLabel.setText("Scanning source directories...");
        ctx.getBackgroundExecutor().submit(() -> {
            BackupEngine.BackupPreview preview = ctx.getBackupEngine().previewFiles(job);
            Platform.runLater(() -> {
                previewTable.setItems(FXCollections.observableArrayList(preview.files()));
                String msg = String.format("Matched Files: %d | Estimated Uncompressed Size: %s | Excluded/Skipped: %d",
                        preview.files().size(), FormatUtils.formatBytes(preview.totalBytes()), preview.skippedCount());
                if (!preview.warnings().isEmpty()) {
                    msg += " | Warnings: " + preview.warnings().size();
                }
                estimateSummaryLabel.setText(msg);
            });
        });
    }

    private void startBackup() {
        if (activeHandle != null) {
            UiHelpers.showWarning(root.getScene().getWindow(), "Backup Running", "A backup job is already in progress.");
            return;
        }
        BackupJob job = saveCurrentJob(false);
        if (job == null) {
            return;
        }

        char[] password = null;
        if (job.isEncryptionEnabled()) {
            String typed = encryptionPasswordField.getText();
            if (typed != null && !typed.isEmpty()) {
                password = typed.toCharArray();
            } else {
                Optional<char[]> prompted = UiHelpers.promptPassword(root.getScene().getWindow(),
                        "Encryption Password Required", "Enter password for encrypted job '" + job.getName() + "':");
                if (prompted.isEmpty()) {
                    return;
                }
                password = prompted.get();
            }
        }

        final char[] finalPw = password;
        activeHandle = new BackupExecutionHandle();
        startBtn.setDisable(true);
        pauseResumeBtn.setDisable(false);
        pauseResumeBtn.setText("Pause");
        cancelBtn.setDisable(false);
        progressBar.setProgress(0);
        runSummaryLabel.setText("");

        ctx.getBackgroundExecutor().submit(() -> {
            BackupSession session = ctx.getBackupEngine().executeBackup(job, job.getBackupType(), finalPw, activeHandle, p ->
                    Platform.runLater(() -> {
                        progressBar.setProgress(p.getFraction());
                        runStatusLabel.setText("Status: " + p.status() + " — " + p.phaseMessage());
                        runStatsLabel.setText(String.format(
                                "Processed: %d / %d | Skipped: %d | Failed: %d | Data: %s / %s | Speed: %s",
                                p.processedFiles(), p.totalFiles(), p.skippedFiles(), p.failedFiles(),
                                FormatUtils.formatBytes(p.processedBytes()), FormatUtils.formatBytes(p.totalBytes()),
                                FormatUtils.formatSpeed(p.bytesPerSecond())));
                        if (progressListener != null) {
                            progressListener.accept(p);
                        }
                    }));

            Platform.runLater(() -> {
                activeHandle = null;
                startBtn.setDisable(false);
                pauseResumeBtn.setDisable(true);
                pauseResumeBtn.setText("Pause");
                cancelBtn.setDisable(true);
                if (session.getStatus() == BackupSessionStatus.COMPLETED) {
                    progressBar.setProgress(1.0);
                    runSummaryLabel.setText(String.format(
                            "Completed [%s] | Stored: %s | Verified: %s | Artifact: %s",
                            session.getBackupType().name(),
                            FormatUtils.formatBytes(session.getStoredBytes()),
                            session.isVerified() ? "Yes (SHA-256)" : "Pending",
                            session.getArtifactPath()));
                } else {
                    runSummaryLabel.setText("Finished with status " + session.getStatus()
                            + (session.getErrorMessage() != null ? " — " + session.getErrorMessage() : ""));
                }
                mainController.refreshAllBackgroundAware();
            });
        });
    }

    private void togglePauseResume() {
        BackupExecutionHandle handle = activeHandle;
        if (handle == null) {
            return;
        }
        if (handle.isPaused()) {
            handle.resume();
            pauseResumeBtn.setText("Pause");
        } else {
            handle.pause();
            pauseResumeBtn.setText("Resume");
        }
    }

    private void cancelBackup() {
        BackupExecutionHandle handle = activeHandle;
        if (handle != null) {
            handle.cancel();
            runStatusLabel.setText("Cancelling and cleaning temporary files...");
        }
    }

    private void runRetentionPreview() {
        BackupJob sel = jobsList.getSelectionModel().getSelectedItem();
        if (sel == null) {
            return;
        }
        RetentionService.RetentionCleanupPreview preview = ctx.getRetentionService().previewCleanup(
                sel, sel.getRetentionPolicy(), System.currentTimeMillis());
        String msg = String.format("Kept sessions: %d\nEligible for cleanup: %d\nEstimated space reclaimed: %s",
                preview.keptSessions().size(), preview.deletableSessions().size(),
                FormatUtils.formatBytes(preview.estimatedReclaimBytes()));
        if (preview.deletableSessions().isEmpty()) {
            UiHelpers.showInfo(root.getScene().getWindow(), "Retention Preview", msg + "\n\nNo sessions eligible for cleanup.");
            return;
        }
        if (UiHelpers.confirm(root.getScene().getWindow(), "Retention Cleanup Preview",
                "Delete " + preview.deletableSessions().size() + " expired backup session(s)?",
                msg + "\n\nNote: Only backup artifacts are deleted; source files are never modified.")) {
            int deleted = ctx.getRetentionService().executeCleanup(preview);
            UiHelpers.showInfo(root.getScene().getWindow(), "Cleanup Complete", "Removed " + deleted + " old backup session(s).");
            mainController.refreshAllBackgroundAware();
        }
    }
}
