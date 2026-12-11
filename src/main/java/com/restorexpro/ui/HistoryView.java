package com.restorexpro.ui;

import com.restorexpro.app.AppContext;
import com.restorexpro.backup.BackupSession;
import com.restorexpro.compression.ArchiveManager;
import com.restorexpro.integrity.IntegrityReport;
import com.restorexpro.notifications.AppNotification;
import com.restorexpro.utils.FormatUtils;
import javafx.application.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.ButtonType;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/**
 * Searchable backup session history, archive inspector, and full notification/alert log.
 */
public class HistoryView {

    private final AppContext ctx;
    private final MainController mainController;

    private final TabPane root = new TabPane();

    // Sessions Tab
    private final TextField sessionSearchField = new TextField();
    private final ComboBox<String> statusFilter = new ComboBox<>(
            FXCollections.observableArrayList("ALL", "COMPLETED", "FAILED", "CANCELLED", "INTERRUPTED", "RUNNING"));
    private final TableView<BackupSession> sessionsTable = new TableView<>();

    // Notifications Tab
    private final TextField notifSearchField = new TextField();
    private final ComboBox<String> notifSeverityFilter = new ComboBox<>(
            FXCollections.observableArrayList("ALL", "SUCCESS", "INFO", "WARNING", "ERROR"));
    private final TableView<AppNotification> notifTable = new TableView<>();

    public HistoryView(AppContext ctx, MainController mainController) {
        this.ctx = ctx;
        this.mainController = mainController;

        Tab historyTab = new Tab("Backup Sessions", buildSessionsTab());
        historyTab.setClosable(false);
        Tab alertsTab = new Tab("Notifications & Activity Log", buildNotificationsTab());
        alertsTab.setClosable(false);
        root.getTabs().addAll(historyTab, alertsTab);
    }

    private Node buildSessionsTab() {
        VBox box = new VBox(12);
        box.setPadding(new Insets(12, 0, 0, 0));

        sessionSearchField.setPromptText("Search by job name, session ID, or artifact path...");
        sessionSearchField.textProperty().addListener((obs, o, n) -> refreshSessions());
        statusFilter.setValue("ALL");
        statusFilter.setOnAction(e -> refreshSessions());

        Button inspectBtn = new Button("Inspect Archive");
        inspectBtn.setOnAction(e -> inspectSelectedSession());
        Button verifyBtn = new Button("Verify Integrity");
        verifyBtn.getStyleClass().add("primary-button");
        verifyBtn.setOnAction(e -> verifySelectedSession());

        HBox tools = new HBox(10, sessionSearchField, new Label("Status:"), statusFilter, inspectBtn, verifyBtn);
        HBox.setHgrow(sessionSearchField, Priority.ALWAYS);

        sessionsTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        TableColumn<BackupSession, String> cId = new TableColumn<>("ID");
        cId.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getId().substring(0, 8)));
        TableColumn<BackupSession, String> cJob = new TableColumn<>("Job");
        cJob.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getJobName()));
        TableColumn<BackupSession, String> cType = new TableColumn<>("Type");
        cType.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getBackupType().name()));
        TableColumn<BackupSession, String> cStat = new TableColumn<>("Status");
        cStat.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getStatus().name()));
        TableColumn<BackupSession, String> cFiles = new TableColumn<>("Files (Proc/Skip/Fail)");
        cFiles.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().getProcessedFiles() + " / " + c.getValue().getSkippedFiles() + " / " + c.getValue().getFailedFiles()));
        TableColumn<BackupSession, String> cStored = new TableColumn<>("Stored Size");
        cStored.setCellValueFactory(c -> new SimpleStringProperty(FormatUtils.formatBytes(c.getValue().getStoredBytes())));
        TableColumn<BackupSession, String> cVer = new TableColumn<>("Verified");
        cVer.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().isVerified() ? "Verified" : "No"));
        TableColumn<BackupSession, String> cTime = new TableColumn<>("Started");
        cTime.setCellValueFactory(c -> new SimpleStringProperty(FormatUtils.formatTimestamp(c.getValue().getStartedAt())));
        TableColumn<BackupSession, String> cErr = new TableColumn<>("Notes / Error");
        cErr.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().getErrorMessage() != null ? c.getValue().getErrorMessage() : c.getValue().getArtifactPath()));
        sessionsTable.getColumns().addAll(cId, cJob, cType, cStat, cFiles, cStored, cVer, cTime, cErr);

        ContextMenu menu = new ContextMenu();
        MenuItem mInspect = new MenuItem("Inspect Archive Entries");
        mInspect.setOnAction(e -> inspectSelectedSession());
        MenuItem mVerify = new MenuItem("Verify SHA-256 Integrity");
        mVerify.setOnAction(e -> verifySelectedSession());
        MenuItem mRestore = new MenuItem("Open Restore Center");
        mRestore.setOnAction(e -> mainController.showRestoreCenter());
        menu.getItems().addAll(mInspect, mVerify, mRestore);
        sessionsTable.setContextMenu(menu);

        VBox card = UiHelpers.createCard("Backup Session Catalog", tools, sessionsTable);
        VBox.setVgrow(sessionsTable, Priority.ALWAYS);
        VBox.setVgrow(card, Priority.ALWAYS);
        box.getChildren().add(card);
        return box;
    }

    private Node buildNotificationsTab() {
        VBox box = new VBox(12);
        box.setPadding(new Insets(12, 0, 0, 0));

        notifSearchField.setPromptText("Search alerts...");
        notifSearchField.textProperty().addListener((obs, o, n) -> refreshNotifications());
        notifSeverityFilter.setValue("ALL");
        notifSeverityFilter.setOnAction(e -> refreshNotifications());

        Button ackBtn = new Button("Acknowledge Selected");
        ackBtn.setOnAction(e -> {
            AppNotification sel = notifTable.getSelectionModel().getSelectedItem();
            if (sel != null) {
                ctx.getNotificationService().acknowledge(sel.getId());
                refreshNotifications();
                mainController.updateAlertBadge();
            }
        });
        Button ackAllBtn = new Button("Acknowledge All");
        ackAllBtn.getStyleClass().add("primary-button");
        ackAllBtn.setOnAction(e -> {
            ctx.getNotificationService().acknowledgeAll();
            refreshNotifications();
            mainController.updateAlertBadge();
        });

        HBox tools = new HBox(10, notifSearchField, new Label("Severity:"), notifSeverityFilter, ackBtn, ackAllBtn);
        HBox.setHgrow(notifSearchField, Priority.ALWAYS);

        notifTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        TableColumn<AppNotification, String> nSev = new TableColumn<>("Severity");
        nSev.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getSeverity().name()));
        TableColumn<AppNotification, String> nType = new TableColumn<>("Type");
        nType.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getType().name()));
        TableColumn<AppNotification, String> nTitle = new TableColumn<>("Title");
        nTitle.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getTitle()));
        TableColumn<AppNotification, String> nMsg = new TableColumn<>("Message");
        nMsg.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getMessage()));
        TableColumn<AppNotification, String> nTime = new TableColumn<>("Timestamp");
        nTime.setCellValueFactory(c -> new SimpleStringProperty(FormatUtils.formatTimestamp(c.getValue().getCreatedAt())));
        TableColumn<AppNotification, String> nAck = new TableColumn<>("Status");
        nAck.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().isAcknowledged() ? "Acknowledged" : "Unread"));
        notifTable.getColumns().addAll(nSev, nType, nTitle, nMsg, nTime, nAck);

        VBox card = UiHelpers.createCard("Notification History", tools, notifTable);
        VBox.setVgrow(notifTable, Priority.ALWAYS);
        VBox.setVgrow(card, Priority.ALWAYS);
        box.getChildren().add(card);
        return box;
    }

    public Node getView() {
        return root;
    }

    public void selectNotificationsTab() {
        root.getSelectionModel().select(1);
    }

    public void refresh() {
        refreshSessions();
        refreshNotifications();
    }

    private void refreshSessions() {
        String q = sessionSearchField.getText() == null ? "" : sessionSearchField.getText().trim().toLowerCase();
        String st = statusFilter.getValue();
        List<BackupSession> filtered = ctx.getSessionRepository().findAll().stream()
                .filter(s -> "ALL".equals(st) || s.getStatus().name().equals(st))
                .filter(s -> q.isEmpty()
                        || s.getJobName().toLowerCase().contains(q)
                        || s.getId().toLowerCase().contains(q)
                        || (s.getArtifactPath() != null && s.getArtifactPath().toLowerCase().contains(q)))
                .toList();
        sessionsTable.setItems(FXCollections.observableArrayList(filtered));
    }

    private void refreshNotifications() {
        String q = notifSearchField.getText() == null ? "" : notifSearchField.getText().trim().toLowerCase();
        String sev = notifSeverityFilter.getValue();
        List<AppNotification> filtered = ctx.getNotificationService().getRecent(200).stream()
                .filter(n -> "ALL".equals(sev) || n.getSeverity().name().equals(sev))
                .filter(n -> q.isEmpty()
                        || n.getTitle().toLowerCase().contains(q)
                        || n.getMessage().toLowerCase().contains(q))
                .toList();
        notifTable.setItems(FXCollections.observableArrayList(filtered));
    }

    private void inspectSelectedSession() {
        BackupSession s = sessionsTable.getSelectionModel().getSelectedItem();
        if (s == null || s.getArtifactPath() == null) {
            UiHelpers.showWarning(root.getScene().getWindow(), "Inspect Archive", "Select a session with an artifact.");
            return;
        }
        Path artifact = Path.of(s.getArtifactPath());
        if (!Files.exists(artifact)) {
            UiHelpers.showError(root.getScene().getWindow(), "Missing Artifact", "Artifact not found: " + artifact);
            return;
        }
        if (!s.isCompressed() || s.isEncrypted()) {
            // Show cataloged entries directly without exposing decrypted temp archive
            var entries = ctx.getFileMetadataRepository().findBySessionId(s.getId());
            StringBuilder sb = new StringBuilder();
            entries.forEach(e -> sb.append(e.getEntryPath()).append(" | ").append(FormatUtils.formatBytes(e.getFileSize()))
                    .append(" | SHA256=").append(e.getSha256Hash()).append('\n'));
            UiHelpers.showInfo(root.getScene().getWindow(), "Catalog Inspection (" + entries.size() + " entries)",
                    sb.isEmpty() ? "(Empty session)" : sb.toString());
            return;
        }

        try {
            List<ArchiveManager.ArchiveEntryInfo> entries = ctx.getArchiveManager().listEntries(artifact);
            TableView<ArchiveManager.ArchiveEntryInfo> tbl = new TableView<>(FXCollections.observableArrayList(entries));
            tbl.setPrefSize(720, 400);
            tbl.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
            TableColumn<ArchiveManager.ArchiveEntryInfo, String> eName = new TableColumn<>("Archive Entry");
            eName.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().name()));
            TableColumn<ArchiveManager.ArchiveEntryInfo, String> eSize = new TableColumn<>("Original");
            eSize.setCellValueFactory(c -> new SimpleStringProperty(FormatUtils.formatBytes(c.getValue().size())));
            TableColumn<ArchiveManager.ArchiveEntryInfo, String> eComp = new TableColumn<>("Compressed");
            eComp.setCellValueFactory(c -> new SimpleStringProperty(FormatUtils.formatBytes(c.getValue().compressedSize())));
            TableColumn<ArchiveManager.ArchiveEntryInfo, String> eCrc = new TableColumn<>("CRC32");
            eCrc.setCellValueFactory(c -> new SimpleStringProperty(Long.toHexString(c.getValue().crc())));
            tbl.getColumns().addAll(eName, eSize, eComp, eCrc);

            Dialog<Void> dlg = new Dialog<>();
            dlg.initOwner(root.getScene().getWindow());
            dlg.setTitle("ZIP Archive Inspector — " + artifact.getFileName());
            dlg.getDialogPane().setContent(tbl);
            dlg.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
            dlg.showAndWait();
        } catch (Exception ex) {
            UiHelpers.showError(root.getScene().getWindow(), "Archive Inspection Failed", ex.getMessage());
        }
    }

    private void verifySelectedSession() {
        BackupSession s = sessionsTable.getSelectionModel().getSelectedItem();
        if (s == null) {
            return;
        }
        char[] pw = null;
        if (s.isEncrypted()) {
            Optional<char[]> opt = UiHelpers.promptPassword(root.getScene().getWindow(),
                    "Verify Encrypted Session", "Enter password to verify session " + s.getJobName() + ":");
            if (opt.isEmpty()) {
                return;
            }
            pw = opt.get();
        }
        final char[] finalPw = pw;
        ctx.getBackgroundExecutor().submit(() -> {
            IntegrityReport rep = ctx.getIntegrityChecker().verifySession(s, finalPw);
            Platform.runLater(() -> {
                mainController.refreshAllBackgroundAware();
                UiHelpers.showInfo(root.getScene().getWindow(), "Integrity Result",
                        String.format("Status: %s | Checked: %d | Valid: %d | Missing: %d | Corrupted: %d",
                                rep.getStatus(), rep.getTotalChecked(), rep.getValidCount(),
                                rep.getMissingCount(), rep.getCorruptedCount()));
            });
        });
    }
}
