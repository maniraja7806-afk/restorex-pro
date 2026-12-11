package com.restorexpro.ui;

import com.restorexpro.app.AppContext;
import com.restorexpro.backup.BackedUpFileMetadata;
import com.restorexpro.backup.BackupSession;
import com.restorexpro.backup.BackupSessionStatus;
import com.restorexpro.restore.ConflictResolution;
import com.restorexpro.restore.RestoreReport;
import com.restorexpro.utils.FormatUtils;
import com.restorexpro.versioning.FileVersion;
import javafx.application.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.RadioButton;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * Reliable file restoration and file version history browsing center.
 */
public class RestoreCenterView {

    private final AppContext ctx;
    private final MainController mainController;

    private final TabPane root = new TabPane();

    // Tab 1: Restore
    private final TableView<BackupSession> sessionsTable = new TableView<>();
    private final TextField fileSearchField = new TextField();
    private final TableView<BackedUpFileMetadata> filesTable = new TableView<>();
    private final RadioButton restoreOriginalRadio = new RadioButton("Restore to Original Location");
    private final RadioButton restoreCustomRadio = new RadioButton("Restore to Custom Folder:");
    private final TextField customTargetField = new TextField();
    private final CheckBox preserveStructureCheck = new CheckBox("Preserve Original Folder Structure");
    private final ComboBox<ConflictResolution> conflictPolicyCombo = new ComboBox<>(
            FXCollections.observableArrayList(ConflictResolution.values()));
    private final ProgressBar restoreProgress = new ProgressBar(0);
    private final Label restoreStatusLabel = new Label("Select a completed backup session or search backed-up files.");

    // Tab 2: File Version History
    private final TextField versionSearchField = new TextField();
    private final TableView<FileVersion> versionsTable = new TableView<>();
    private final Label versionComparisonLabel = new Label("Select 2 versions (Ctrl+Click) to compare metadata, or select 1 to restore.");

    private List<BackedUpFileMetadata> loadedSnapshot = List.of();

    public RestoreCenterView(AppContext ctx, MainController mainController) {
        this.ctx = ctx;
        this.mainController = mainController;

        Tab restoreTab = new Tab("Backup Restoration", buildRestoreTab());
        restoreTab.setClosable(false);
        Tab versionsTab = new Tab("File Version History", buildVersionsTab());
        versionsTab.setClosable(false);

        root.getTabs().addAll(restoreTab, versionsTab);
    }

    private Node buildRestoreTab() {
        VBox box = new VBox(12);
        box.setPadding(new Insets(12, 0, 0, 0));

        sessionsTable.setPrefHeight(165);
        sessionsTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        TableColumn<BackupSession, String> sJob = new TableColumn<>("Job");
        sJob.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getJobName()));
        TableColumn<BackupSession, String> sType = new TableColumn<>("Type");
        sType.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getBackupType().name()));
        TableColumn<BackupSession, String> sTime = new TableColumn<>("Timestamp");
        sTime.setCellValueFactory(c -> new SimpleStringProperty(FormatUtils.formatTimestamp(c.getValue().getStartedAt())));
        TableColumn<BackupSession, String> sFiles = new TableColumn<>("Files");
        sFiles.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().getProcessedFiles())));
        TableColumn<BackupSession, String> sEnc = new TableColumn<>("Encrypted");
        sEnc.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().isEncrypted() ? "AES-256-GCM" : "No"));
        TableColumn<BackupSession, String> sVer = new TableColumn<>("Verified");
        sVer.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().isVerified() ? "Verified" : "Unverified"));
        sessionsTable.getColumns().addAll(sJob, sType, sTime, sFiles, sEnc, sVer);
        sessionsTable.getSelectionModel().selectedItemProperty().addListener((obs, o, n) -> {
            if (n != null) {
                loadSessionSnapshot(n);
            }
        });

        fileSearchField.setPromptText("Filter files in snapshot or search catalog (e.g. report.pdf)...");
        fileSearchField.textProperty().addListener((obs, o, n) -> filterLoadedFiles());
        Button globalSearchBtn = new Button("Search All Backups");
        globalSearchBtn.setOnAction(e -> searchAcrossAllBackups());
        HBox searchRow = new HBox(8, fileSearchField, globalSearchBtn);
        HBox.setHgrow(fileSearchField, Priority.ALWAYS);

        filesTable.setPrefHeight(220);
        filesTable.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
        filesTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        TableColumn<BackedUpFileMetadata, String> fRel = new TableColumn<>("File Path");
        fRel.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getRelativePath()));
        TableColumn<BackedUpFileMetadata, String> fSize = new TableColumn<>("Size");
        fSize.setCellValueFactory(c -> new SimpleStringProperty(FormatUtils.formatBytes(c.getValue().getFileSize())));
        TableColumn<BackedUpFileMetadata, String> fMod = new TableColumn<>("Modified");
        fMod.setCellValueFactory(c -> new SimpleStringProperty(FormatUtils.formatTimestamp(c.getValue().getLastModifiedMs())));
        TableColumn<BackedUpFileMetadata, String> fHash = new TableColumn<>("SHA-256");
        fHash.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().getSha256Hash() != null && c.getValue().getSha256Hash().length() > 12
                        ? c.getValue().getSha256Hash().substring(0, 12) + "..." : ""));
        TableColumn<BackedUpFileMetadata, String> fRoot = new TableColumn<>("Original Root");
        fRoot.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getSourceRoot()));
        filesTable.getColumns().addAll(fRel, fSize, fMod, fHash, fRoot);

        ToggleGroup tg = new ToggleGroup();
        restoreOriginalRadio.setToggleGroup(tg);
        restoreCustomRadio.setToggleGroup(tg);
        restoreCustomRadio.setSelected(true);
        preserveStructureCheck.setSelected(true);
        conflictPolicyCombo.setValue(ConflictResolution.ASK);

        customTargetField.setPromptText("Select destination folder for restoration...");
        customTargetField.setText(Path.of(System.getProperty("user.home"), "RestoreXProRestored").toString());
        Button browseTargetBtn = new Button("Browse...");
        browseTargetBtn.setOnAction(e -> UiHelpers.chooseDirectory(
                root.getScene().getWindow(), "Select Restore Target Folder", customTargetField.getText())
                .ifPresent(p -> customTargetField.setText(p.toString())));

        HBox targetRow = new HBox(10, restoreOriginalRadio, restoreCustomRadio, customTargetField, browseTargetBtn);
        HBox.setHgrow(customTargetField, Priority.ALWAYS);

        Button restoreSelectedBtn = new Button("Restore Selected Files");
        restoreSelectedBtn.getStyleClass().add("primary-button");
        restoreSelectedBtn.setOnAction(e -> executeRestore(false));

        Button restoreAllBtn = new Button("Restore Complete Backup");
        restoreAllBtn.getStyleClass().add("success-button");
        restoreAllBtn.setOnAction(e -> executeRestore(true));

        Button previewConflictsBtn = new Button("Preview Conflicts");
        previewConflictsBtn.setOnAction(e -> previewRestoreConflicts());

        HBox optionsRow = new HBox(12, preserveStructureCheck, new Label("Conflict Policy:"), conflictPolicyCombo,
                previewConflictsBtn, restoreSelectedBtn, restoreAllBtn);

        restoreProgress.setMaxWidth(Double.MAX_VALUE);
        VBox targetCard = UiHelpers.createCard("Restoration Options & Execution",
                targetRow, optionsRow, restoreProgress, restoreStatusLabel);

        VBox filesCard = UiHelpers.createCard("Backed-Up Files (Point-in-Time Snapshot)", searchRow, filesTable);
        VBox.setVgrow(filesCard, Priority.ALWAYS);

        box.getChildren().addAll(
                UiHelpers.createCard("Completed Backup Sessions", sessionsTable),
                filesCard,
                targetCard
        );
        return box;
    }

    private Node buildVersionsTab() {
        VBox box = new VBox(12);
        box.setPadding(new Insets(12, 0, 0, 0));

        versionSearchField.setPromptText("Search file versions by path or filename...");
        Button searchBtn = new Button("Search Versions");
        searchBtn.setOnAction(e -> refreshVersions());
        versionSearchField.setOnAction(e -> refreshVersions());

        Button compareBtn = new Button("Compare Selected (2)");
        compareBtn.setOnAction(e -> compareSelectedVersions());

        Button restoreVerBtn = new Button("Restore Selected Version");
        restoreVerBtn.getStyleClass().add("primary-button");
        restoreVerBtn.setOnAction(e -> restoreSelectedVersion());

        Button enforceLimitBtn = new Button("Cleanup Excess Versions");
        enforceLimitBtn.setOnAction(e -> {
            int max = ctx.getSettingsService().getSettings().getMaxVersionsPerFile();
            if (UiHelpers.confirm(root.getScene().getWindow(), "Cleanup File Version Catalog",
                    "Keep latest " + max + " versions per file?",
                    "Removes version index records older than the configured limit.")) {
                int removed = ctx.getVersionHistoryService().enforceMaxVersionsPerFile();
                refreshVersions();
                UiHelpers.showInfo(root.getScene().getWindow(), "Version Cleanup", "Removed " + removed + " old version record(s).");
            }
        });

        HBox tools = new HBox(8, versionSearchField, searchBtn, compareBtn, restoreVerBtn, enforceLimitBtn);
        HBox.setHgrow(versionSearchField, Priority.ALWAYS);

        versionsTable.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
        versionsTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        TableColumn<FileVersion, String> vPath = new TableColumn<>("Relative Path");
        vPath.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getRelativePath()));
        TableColumn<FileVersion, String> vNum = new TableColumn<>("Version");
        vNum.setCellValueFactory(c -> new SimpleStringProperty("v" + c.getValue().getVersionNumber()));
        TableColumn<FileVersion, String> vSize = new TableColumn<>("Size");
        vSize.setCellValueFactory(c -> new SimpleStringProperty(FormatUtils.formatBytes(c.getValue().getFileSize())));
        TableColumn<FileVersion, String> vDate = new TableColumn<>("Backup Timestamp");
        vDate.setCellValueFactory(c -> new SimpleStringProperty(FormatUtils.formatTimestamp(c.getValue().getCreatedAt())));
        TableColumn<FileVersion, String> vHash = new TableColumn<>("SHA-256");
        vHash.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getSha256Hash()));
        TableColumn<FileVersion, String> vSess = new TableColumn<>("Session ID");
        vSess.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getSessionId().substring(0, 8)));
        versionsTable.getColumns().addAll(vPath, vNum, vSize, vDate, vHash, vSess);

        VBox card = UiHelpers.createCard("Tracked File Versions", tools, versionsTable, versionComparisonLabel);
        VBox.setVgrow(versionsTable, Priority.ALWAYS);
        VBox.setVgrow(card, Priority.ALWAYS);
        box.getChildren().add(card);
        return box;
    }

    public Node getView() {
        return root;
    }

    public void refresh() {
        List<BackupSession> completed = ctx.getSessionRepository().findAll().stream()
                .filter(s -> s.getStatus() == BackupSessionStatus.COMPLETED)
                .toList();
        sessionsTable.setItems(FXCollections.observableArrayList(completed));
        if (!completed.isEmpty() && sessionsTable.getSelectionModel().getSelectedItem() == null) {
            sessionsTable.getSelectionModel().selectFirst();
        }
        refreshVersions();
    }

    private void loadSessionSnapshot(BackupSession session) {
        loadedSnapshot = ctx.getRestoreEngine().getRestorableSnapshot(session);
        filterLoadedFiles();
        restoreStatusLabel.setText("Loaded " + loadedSnapshot.size() + " restorable file(s) from session " + session.getId().substring(0, 8));
    }

    private void filterLoadedFiles() {
        String q = fileSearchField.getText() == null ? "" : fileSearchField.getText().trim().toLowerCase();
        List<BackedUpFileMetadata> filtered = loadedSnapshot.stream()
                .filter(f -> q.isEmpty() || f.getRelativePath().toLowerCase().contains(q) || f.getFileName().toLowerCase().contains(q))
                .toList();
        filesTable.setItems(FXCollections.observableArrayList(filtered));
    }

    private void searchAcrossAllBackups() {
        String q = fileSearchField.getText();
        loadedSnapshot = ctx.getFileMetadataRepository().searchFiles(q, null);
        filesTable.setItems(FXCollections.observableArrayList(loadedSnapshot));
        restoreStatusLabel.setText("Found " + loadedSnapshot.size() + " matching backed-up file entries across all sessions.");
    }

    private void previewRestoreConflicts() {
        List<BackedUpFileMetadata> selected = new ArrayListSelectedOrAll(filesTable).items();
        if (selected.isEmpty()) {
            UiHelpers.showWarning(root.getScene().getWindow(), "No Files", "No files available to preview.");
            return;
        }
        boolean toOrig = restoreOriginalRadio.isSelected();
        Path customDir = Path.of(customTargetField.getText().trim());
        List<Path> conflicts = ctx.getRestoreEngine().detectConflicts(selected, toOrig, customDir, preserveStructureCheck.isSelected());
        UiHelpers.showInfo(root.getScene().getWindow(), "Conflict Preview",
                "Files checked: " + selected.size() + "\nExisting target conflicts detected: " + conflicts.size()
                        + (conflicts.isEmpty() ? "" : "\nFirst conflict: " + conflicts.get(0)));
    }

    private void executeRestore(boolean restoreComplete) {
        BackupSession session = sessionsTable.getSelectionModel().getSelectedItem();
        if (session == null) {
            UiHelpers.showWarning(root.getScene().getWindow(), "No Session Selected", "Select a completed backup session first.");
            return;
        }
        List<BackedUpFileMetadata> items = restoreComplete
                ? loadedSnapshot
                : List.copyOf(filesTable.getSelectionModel().getSelectedItems());
        if (items.isEmpty()) {
            UiHelpers.showWarning(root.getScene().getWindow(), "No Files Selected", "Select one or more files or use 'Restore Complete Backup'.");
            return;
        }
        boolean toOrig = restoreOriginalRadio.isSelected();
        Path customDir = Path.of(customTargetField.getText().trim());
        boolean preserve = preserveStructureCheck.isSelected();
        ConflictResolution policy = conflictPolicyCombo.getValue();

        restoreProgress.setProgress(0);
        restoreStatusLabel.setText("Restoring " + items.size() + " file(s)...");

        ctx.getBackgroundExecutor().submit(() -> {
            RestoreReport report = ctx.getRestoreEngine().restoreFiles(
                    session, items, toOrig, customDir, preserve, policy,
                    (existingTarget, incoming) -> {
                        CompletableFuture<ConflictResolution> future = new CompletableFuture<>();
                        Platform.runLater(() -> future.complete(
                                UiHelpers.promptFileConflict(root.getScene().getWindow(), existingTarget, incoming)));
                        return future.join();
                    },
                    s -> {
                        CompletableFuture<char[]> future = new CompletableFuture<>();
                        Platform.runLater(() -> {
                            Optional<char[]> pw = UiHelpers.promptPassword(root.getScene().getWindow(),
                                    "Encrypted Backup", "Enter decryption password for session " + s.getJobName() + ":");
                            future.complete(pw.orElse(null));
                        });
                        return future.join();
                    },
                    p -> Platform.runLater(() -> {
                        restoreProgress.setProgress(p.totalFiles() > 0 ? (double) p.processedFiles() / p.totalFiles() : 0);
                        restoreStatusLabel.setText(p.message() + " (" + p.processedFiles() + "/" + p.totalFiles() + ")");
                    }));

            Platform.runLater(() -> {
                restoreProgress.setProgress(1.0);
                String summary = String.format("Restore %s | Restored: %d | Skipped: %d | Renamed: %d | Failed: %d | Bytes: %s",
                        report.getStatus(), report.getFilesRestored(), report.getFilesSkipped(),
                        report.getFilesRenamed(), report.getFilesFailed(), FormatUtils.formatBytes(report.getBytesRestored()));
                restoreStatusLabel.setText(summary);
                mainController.refreshAllBackgroundAware();
                UiHelpers.showInfo(root.getScene().getWindow(), "Restoration Report", summary);
            });
        });
    }

    private void refreshVersions() {
        versionsTable.setItems(FXCollections.observableArrayList(
                ctx.getVersionHistoryService().searchVersions(versionSearchField.getText())));
    }

    private void compareSelectedVersions() {
        List<FileVersion> sel = versionsTable.getSelectionModel().getSelectedItems();
        if (sel.size() != 2) {
            UiHelpers.showWarning(root.getScene().getWindow(), "Compare Versions", "Please select exactly 2 versions using Ctrl+Click.");
            return;
        }
        FileVersion v1 = sel.get(0).getVersionNumber() <= sel.get(1).getVersionNumber() ? sel.get(0) : sel.get(1);
        FileVersion v2 = v1 == sel.get(0) ? sel.get(1) : sel.get(0);
        versionComparisonLabel.setText(ctx.getVersionHistoryService().compareVersionsSummary(v1, v2));
    }

    private void restoreSelectedVersion() {
        FileVersion v = versionsTable.getSelectionModel().getSelectedItem();
        if (v == null) {
            UiHelpers.showWarning(root.getScene().getWindow(), "No Version Selected", "Select a file version to restore.");
            return;
        }
        Optional<Path> targetDir = UiHelpers.chooseDirectory(root.getScene().getWindow(),
                "Select Folder to Restore Version v" + v.getVersionNumber(),
                Path.of(System.getProperty("user.home"), "RestoreXProRestored").toString());
        if (targetDir.isEmpty()) {
            return;
        }
        ctx.getBackgroundExecutor().submit(() -> {
            RestoreReport report = ctx.getRestoreEngine().restoreVersion(
                    v, false, targetDir.get(), ConflictResolution.ASK,
                    (existing, incoming) -> {
                        CompletableFuture<ConflictResolution> f = new CompletableFuture<>();
                        Platform.runLater(() -> f.complete(UiHelpers.promptFileConflict(root.getScene().getWindow(), existing, incoming)));
                        return f.join();
                    },
                    s -> {
                        CompletableFuture<char[]> f = new CompletableFuture<>();
                        Platform.runLater(() -> f.complete(UiHelpers.promptPassword(
                                root.getScene().getWindow(), "Encrypted Backup", "Enter decryption password:").orElse(null)));
                        return f.join();
                    });
            Platform.runLater(() -> {
                mainController.refreshAllBackgroundAware();
                UiHelpers.showInfo(root.getScene().getWindow(), "Version Restored",
                        "Status: " + report.getStatus() + " | Files restored: " + report.getFilesRestored());
            });
        });
    }

    private record ArrayListSelectedOrAll(TableView<BackedUpFileMetadata> table) {
        List<BackedUpFileMetadata> items() {
            var sel = table.getSelectionModel().getSelectedItems();
            return sel.isEmpty() ? List.copyOf(table.getItems()) : List.copyOf(sel);
        }
    }
}
