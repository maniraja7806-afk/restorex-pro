package com.restorexpro.ui;

import com.restorexpro.app.AppContext;
import com.restorexpro.backup.BackupProgress;
import com.restorexpro.backup.BackupSession;
import com.restorexpro.backup.BackupSessionStatus;
import com.restorexpro.notifications.AppNotification;
import com.restorexpro.storage.StorageDestinationService;
import com.restorexpro.utils.FormatUtils;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.PieChart;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.util.List;
import java.util.Map;

/**
 * Executive dashboard displaying KPIs, active backup progress, storage charts, and recent activity.
 */
public class OverviewView {

    private final AppContext ctx;
    private final MainController mainController;

    private final Label totalBackedUpVal = new Label("0 B");
    private final Label protectedJobsVal = new Label("0");
    private final Label verifiedSessionsVal = new Label("0");
    private final Label freeStorageVal = new Label("0 B");

    private final Label liveJobLabel = new Label("No active backup running");
    private final Label liveStatsLabel = new Label("Ready to run or schedule a backup.");
    private final ProgressBar liveProgressBar = new ProgressBar(0);

    private final BarChart<String, Number> jobStorageChart;
    private final PieChart typePieChart = new PieChart();

    private final TableView<BackupSession> recentSessionsTable = new TableView<>();
    private final TableView<AppNotification> notificationsTable = new TableView<>();
    private final ComboBox<String> severityFilter = new ComboBox<>(
            FXCollections.observableArrayList("ALL", "SUCCESS", "INFO", "WARNING", "ERROR"));

    private final ScrollPane root;

    public OverviewView(AppContext ctx, MainController mainController) {
        this.ctx = ctx;
        this.mainController = mainController;

        CategoryAxis xAxis = new CategoryAxis();
        NumberAxis yAxis = new NumberAxis();
        yAxis.setLabel("MB");
        this.jobStorageChart = new BarChart<>(xAxis, yAxis);
        this.jobStorageChart.setLegendVisible(false);
        this.jobStorageChart.setAnimated(false);
        this.jobStorageChart.setPrefHeight(250);
        this.typePieChart.setAnimated(false);
        this.typePieChart.setLabelsVisible(false);
        this.typePieChart.setPrefHeight(250);

        VBox layout = new VBox(16);
        layout.setPadding(new Insets(2));

        // 1. KPI Cards Row
        GridPane kpiGrid = new GridPane();
        kpiGrid.setHgap(14);
        kpiGrid.setVgap(14);
        VBox c1 = UiHelpers.createMetricCard("TOTAL BACKUP STORAGE", totalBackedUpVal, "Across all completed backups");
        VBox c2 = UiHelpers.createMetricCard("CONFIGURED JOBS", protectedJobsVal, "Full / Incremental / Differential");
        VBox c3 = UiHelpers.createMetricCard("VERIFIED SESSIONS", verifiedSessionsVal, "SHA-256 verified sets");
        VBox c4 = UiHelpers.createMetricCard("AVAILABLE DESTINATION SPACE", freeStorageVal, "Online destination free capacity");
        GridPane.setHgrow(c1, Priority.ALWAYS);
        GridPane.setHgrow(c2, Priority.ALWAYS);
        GridPane.setHgrow(c3, Priority.ALWAYS);
        GridPane.setHgrow(c4, Priority.ALWAYS);
        kpiGrid.addRow(0, c1, c2, c3, c4);

        // 2. Live Progress Card
        liveProgressBar.setMaxWidth(Double.MAX_VALUE);
        liveProgressBar.setPrefHeight(12);
        Button openBackupBtn = new Button("Open Backup Center");
        openBackupBtn.getStyleClass().add("primary-button");
        openBackupBtn.setOnAction(e -> mainController.showBackupCenter());
        Button quickRestoreBtn = new Button("Open Restore Center");
        quickRestoreBtn.setOnAction(e -> mainController.showRestoreCenter());
        HBox liveHeader = new HBox(10, liveJobLabel);
        HBox liveActions = new HBox(10, openBackupBtn, quickRestoreBtn);
        VBox liveCard = UiHelpers.createCard("Active Operation Status", liveHeader, liveProgressBar, liveStatsLabel, liveActions);

        // 3. Charts Row
        HBox chartsRow = new HBox(14);
        VBox chartLeft = UiHelpers.createCard("Storage by Backup Job (MB)", jobStorageChart);
        VBox chartRight = UiHelpers.createCard("Backed-Up Volume by File Type", typePieChart);
        HBox.setHgrow(chartLeft, Priority.ALWAYS);
        HBox.setHgrow(chartRight, Priority.ALWAYS);
        chartsRow.getChildren().addAll(chartLeft, chartRight);

        // 4. Recent Activity & Notifications
        setupTables();
        severityFilter.setValue("ALL");
        severityFilter.setOnAction(e -> refreshNotifications());
        Button ackAllBtn = new Button("Acknowledge All");
        ackAllBtn.setOnAction(e -> {
            ctx.getNotificationService().acknowledgeAll();
            refreshNotifications();
            mainController.updateAlertBadge();
        });
        HBox notifTools = new HBox(10, new Label("Severity:"), severityFilter, ackAllBtn);

        HBox bottomRow = new HBox(14);
        VBox sessionsCard = UiHelpers.createCard("Recent Backup Sessions", recentSessionsTable);
        VBox alertsCard = UiHelpers.createCard("Recent Alerts & Activity", notifTools, notificationsTable);
        HBox.setHgrow(sessionsCard, Priority.ALWAYS);
        HBox.setHgrow(alertsCard, Priority.ALWAYS);
        bottomRow.getChildren().addAll(sessionsCard, alertsCard);

        layout.getChildren().addAll(kpiGrid, liveCard, chartsRow, bottomRow);

        this.root = new ScrollPane(layout);
        this.root.setFitToWidth(true);
    }

    private void setupTables() {
        recentSessionsTable.setPrefHeight(230);
        recentSessionsTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        TableColumn<BackupSession, String> colJob = new TableColumn<>("Job");
        colJob.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getJobName()));
        TableColumn<BackupSession, String> colType = new TableColumn<>("Type");
        colType.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getBackupType().name()));
        TableColumn<BackupSession, String> colStatus = new TableColumn<>("Status");
        colStatus.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getStatus().name()));
        TableColumn<BackupSession, String> colSize = new TableColumn<>("Stored");
        colSize.setCellValueFactory(c -> new SimpleStringProperty(FormatUtils.formatBytes(c.getValue().getStoredBytes())));
        TableColumn<BackupSession, String> colTime = new TableColumn<>("Started");
        colTime.setCellValueFactory(c -> new SimpleStringProperty(FormatUtils.formatTimestamp(c.getValue().getStartedAt())));
        recentSessionsTable.getColumns().addAll(colJob, colType, colStatus, colSize, colTime);

        notificationsTable.setPrefHeight(230);
        notificationsTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        TableColumn<AppNotification, String> colSev = new TableColumn<>("Severity");
        colSev.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getSeverity().name()));
        TableColumn<AppNotification, String> colTitle = new TableColumn<>("Event");
        colTitle.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getTitle()));
        TableColumn<AppNotification, String> colMsg = new TableColumn<>("Details");
        colMsg.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getMessage()));
        TableColumn<AppNotification, String> colAck = new TableColumn<>("Ack");
        colAck.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().isAcknowledged() ? "Yes" : "New"));
        notificationsTable.getColumns().addAll(colSev, colTitle, colMsg, colAck);
    }

    public Node getView() {
        return root;
    }

    public void updateLiveProgress(BackupProgress p) {
        if (p == null) {
            return;
        }
        liveJobLabel.setText(p.jobName() + " [" + p.status().name() + "]");
        liveProgressBar.setProgress(p.getFraction());
        liveStatsLabel.setText(String.format("Files: %d/%d | Speed: %s | Current: %s",
                p.processedFiles(), p.totalFiles(), FormatUtils.formatSpeed(p.bytesPerSecond()), p.currentFile()));
    }

    public void refresh() {
        StorageDestinationService.StorageSummary summary = ctx.getDestinationService().buildStorageSummary();
        List<BackupSession> allSessions = ctx.getSessionRepository().findAll();
        long verifiedCount = allSessions.stream()
                .filter(s -> s.getStatus() == BackupSessionStatus.COMPLETED && s.isVerified())
                .count();

        totalBackedUpVal.setText(FormatUtils.formatBytes(summary.totalBackupBytes()));
        protectedJobsVal.setText(String.valueOf(ctx.getJobRepository().findAll().size()));
        verifiedSessionsVal.setText(String.valueOf(verifiedCount));
        freeStorageVal.setText(FormatUtils.formatBytes(summary.availableDestinationBytes()));

        XYChart.Series<String, Number> series = new XYChart.Series<>();
        for (Map.Entry<String, Long> e : summary.storageByJob().entrySet()) {
            series.getData().add(new XYChart.Data<>(e.getKey(), Math.max(0.01, e.getValue() / (1024.0 * 1024.0))));
        }
        jobStorageChart.getData().setAll(series);

        typePieChart.getData().clear();
        for (Map.Entry<String, Long> e : summary.storageByFileType().entrySet()) {
            typePieChart.getData().add(new PieChart.Data(e.getKey() + " (" + FormatUtils.formatBytes(e.getValue()) + ")", e.getValue()));
        }

        recentSessionsTable.setItems(FXCollections.observableArrayList(allSessions.stream().limit(25).toList()));
        refreshNotifications();
    }

    private void refreshNotifications() {
        String filter = severityFilter.getValue();
        List<AppNotification> items = ctx.getNotificationService().getRecent(60).stream()
                .filter(n -> "ALL".equals(filter) || n.getSeverity().name().equals(filter))
                .toList();
        notificationsTable.setItems(FXCollections.observableArrayList(items));
    }
}
