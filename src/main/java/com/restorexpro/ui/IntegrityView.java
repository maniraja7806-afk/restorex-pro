package com.restorexpro.ui;

import com.restorexpro.app.AppContext;
import com.restorexpro.backup.BackupSession;
import com.restorexpro.backup.BackupSessionStatus;
import com.restorexpro.integrity.IntegrityIssue;
import com.restorexpro.integrity.IntegrityReport;
import com.restorexpro.utils.FormatUtils;
import javafx.application.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.util.Optional;

/**
 * Backup archive verification, SHA-256 checksum validation, and source-vs-backup comparison center.
 */
public class IntegrityView {

    private final AppContext ctx;
    private final MainController mainController;

    private final TableView<BackupSession> sessionsTable = new TableView<>();
    private final TableView<IntegrityReport> historyTable = new TableView<>();
    private final TableView<IntegrityIssue> issuesTable = new TableView<>();
    private final Label statusLabel = new Label("Select a backup session to verify integrity without restoring.");

    private final VBox root = new VBox(12);

    public IntegrityView(AppContext ctx, MainController mainController) {
        this.ctx = ctx;
        this.mainController = mainController;
        root.setPadding(new Insets(2));

        sessionsTable.setPrefHeight(165);
        sessionsTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        TableColumn<BackupSession, String> sJob = new TableColumn<>("Job");
        sJob.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getJobName()));
        TableColumn<BackupSession, String> sType = new TableColumn<>("Type");
        sType.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getBackupType().name()));
        TableColumn<BackupSession, String> sTime = new TableColumn<>("Timestamp");
        sTime.setCellValueFactory(c -> new SimpleStringProperty(FormatUtils.formatTimestamp(c.getValue().getStartedAt())));
        TableColumn<BackupSession, String> sVer = new TableColumn<>("Verified");
        sVer.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().isVerified() ? "Yes" : "No"));
        TableColumn<BackupSession, String> sManifest = new TableColumn<>("Manifest SHA-256");
        sManifest.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getManifestHash()));
        sessionsTable.getColumns().addAll(sJob, sType, sTime, sVer, sManifest);

        Button verifyBackupBtn = new Button("Verify Backup Archive & Hashes");
        verifyBackupBtn.getStyleClass().add("primary-button");
        verifyBackupBtn.setOnAction(e -> runArchiveVerification());

        Button compareSourceBtn = new Button("Compare Source vs Backup");
        compareSourceBtn.getStyleClass().add("success-button");
        compareSourceBtn.setOnAction(e -> runSourceComparison());

        historyTable.setPrefHeight(165);
        historyTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        TableColumn<IntegrityReport, String> hJob = new TableColumn<>("Job");
        hJob.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getJobName()));
        TableColumn<IntegrityReport, String> hType = new TableColumn<>("Check Type");
        hType.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getCheckType()));
        TableColumn<IntegrityReport, String> hStat = new TableColumn<>("Result");
        hStat.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getStatus().name()));
        TableColumn<IntegrityReport, String> hCounts = new TableColumn<>("Checked / Valid / Missing / Mod / Corrupt");
        hCounts.setCellValueFactory(c -> new SimpleStringProperty(String.format("%d / %d / %d / %d / %d",
                c.getValue().getTotalChecked(), c.getValue().getValidCount(), c.getValue().getMissingCount(),
                c.getValue().getModifiedCount(), c.getValue().getCorruptedCount())));
        TableColumn<IntegrityReport, String> hTime = new TableColumn<>("Checked At");
        hTime.setCellValueFactory(c -> new SimpleStringProperty(FormatUtils.formatTimestamp(c.getValue().getCheckedAt())));
        historyTable.getColumns().addAll(hJob, hType, hStat, hCounts, hTime);
        historyTable.getSelectionModel().selectedItemProperty().addListener((obs, o, n) -> {
            if (n != null) {
                issuesTable.setItems(FXCollections.observableArrayList(n.getIssues()));
            }
        });

        issuesTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        TableColumn<IntegrityIssue, String> iPath = new TableColumn<>("File Path");
        iPath.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getRelativePath()));
        TableColumn<IntegrityIssue, String> iType = new TableColumn<>("Issue");
        iType.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getIssueType()));
        TableColumn<IntegrityIssue, String> iExp = new TableColumn<>("Expected SHA-256");
        iExp.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getExpectedHash()));
        TableColumn<IntegrityIssue, String> iAct = new TableColumn<>("Actual SHA-256");
        iAct.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getActualHash()));
        TableColumn<IntegrityIssue, String> iDesc = new TableColumn<>("Details");
        iDesc.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getDescription()));
        issuesTable.getColumns().addAll(iPath, iType, iExp, iAct, iDesc);

        VBox issuesCard = UiHelpers.createCard("Verification Issues & Mismatches", issuesTable);
        VBox.setVgrow(issuesTable, Priority.ALWAYS);
        VBox.setVgrow(issuesCard, Priority.ALWAYS);

        root.getChildren().addAll(
                UiHelpers.createCard("Backup Sessions to Verify",
                        sessionsTable,
                        new HBox(10, verifyBackupBtn, compareSourceBtn),
                        statusLabel),
                UiHelpers.createCard("Verification History", historyTable),
                issuesCard
        );
    }

    public Node getView() {
        return root;
    }

    public void refresh() {
        sessionsTable.setItems(FXCollections.observableArrayList(
                ctx.getSessionRepository().findAll().stream()
                        .filter(s -> s.getStatus() == BackupSessionStatus.COMPLETED)
                        .toList()));
        var reports = ctx.getIntegrityReportRepository().findAll();
        historyTable.setItems(FXCollections.observableArrayList(reports));
        if (!reports.isEmpty()) {
            historyTable.getSelectionModel().selectFirst();
        }
    }

    private void runArchiveVerification() {
        BackupSession s = sessionsTable.getSelectionModel().getSelectedItem();
        if (s == null) {
            UiHelpers.showWarning(root.getScene().getWindow(), "Select Session", "Select a completed backup session first.");
            return;
        }
        char[] pw = null;
        if (s.isEncrypted()) {
            Optional<char[]> opt = UiHelpers.promptPassword(root.getScene().getWindow(),
                    "Encrypted Backup Verification", "Enter decryption password for " + s.getJobName() + ":");
            if (opt.isEmpty()) {
                return;
            }
            pw = opt.get();
        }
        final char[] finalPw = pw;
        statusLabel.setText("Computing SHA-256 hashes and verifying backup archive...");
        ctx.getBackgroundExecutor().submit(() -> {
            IntegrityReport rep = ctx.getIntegrityChecker().verifySession(s, finalPw);
            Platform.runLater(() -> {
                statusLabel.setText(String.format("Result: %s | Valid: %d/%d | Missing: %d | Corrupted: %d",
                        rep.getStatus(), rep.getValidCount(), rep.getTotalChecked(), rep.getMissingCount(), rep.getCorruptedCount()));
                issuesTable.setItems(FXCollections.observableArrayList(rep.getIssues()));
                mainController.refreshAllBackgroundAware();
            });
        });
    }

    private void runSourceComparison() {
        BackupSession s = sessionsTable.getSelectionModel().getSelectedItem();
        if (s == null) {
            UiHelpers.showWarning(root.getScene().getWindow(), "Select Session", "Select a completed backup session first.");
            return;
        }
        statusLabel.setText("Comparing live source files against backup SHA-256 catalog...");
        ctx.getBackgroundExecutor().submit(() -> {
            IntegrityReport rep = ctx.getIntegrityChecker().compareSourceVsBackup(s);
            Platform.runLater(() -> {
                statusLabel.setText(String.format("Source vs Backup: %s | Identical: %d | Missing in Source: %d | Modified in Source: %d",
                        rep.getStatus(), rep.getValidCount(), rep.getMissingCount(), rep.getModifiedCount()));
                issuesTable.setItems(FXCollections.observableArrayList(rep.getIssues()));
                mainController.refreshAllBackgroundAware();
            });
        });
    }
}
