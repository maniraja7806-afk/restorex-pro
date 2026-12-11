package com.restorexpro.ui;

import com.restorexpro.app.AppContext;
import com.restorexpro.backup.BackupJob;
import com.restorexpro.backup.BackupSession;
import com.restorexpro.retention.RetentionService;
import com.restorexpro.storage.DestinationType;
import com.restorexpro.storage.StorageDestination;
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
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.nio.file.Path;
import java.util.Map;

/**
 * Storage destinations registry, drive/share health validation, destination switching,
 * storage analytics, and retention cleanup preview.
 */
public class DestinationsView {

    private final AppContext ctx;
    private final MainController mainController;

    private final TextField labelField = new TextField();
    private final TextField pathField = new TextField();
    private final ComboBox<DestinationType> typeCombo = new ComboBox<>(
            FXCollections.observableArrayList(DestinationType.values()));
    private final TableView<StorageDestination> destTable = new TableView<>();

    private final ComboBox<BackupJob> switchJobCombo = new ComboBox<>();
    private final ComboBox<StorageDestination> switchDestCombo = new ComboBox<>();

    private final Label analyticsSummaryLabel = new Label("Total Backup Usage: 0 B");
    private final BarChart<String, Number> jobBarChart;
    private final PieChart fileTypeChart = new PieChart();
    private final TableView<BackupSession> largestSetsTable = new TableView<>();
    private final Label retentionEstimateLabel = new Label("Select a job in Backup Center or run global retention check below.");

    private final ScrollPane root = new ScrollPane();

    public DestinationsView(AppContext ctx, MainController mainController) {
        this.ctx = ctx;
        this.mainController = mainController;

        CategoryAxis x = new CategoryAxis();
        NumberAxis y = new NumberAxis();
        y.setLabel("MB");
        this.jobBarChart = new BarChart<>(x, y);
        this.jobBarChart.setLegendVisible(false);
        this.jobBarChart.setAnimated(false);
        this.jobBarChart.setPrefHeight(220);
        this.fileTypeChart.setAnimated(false);
        this.fileTypeChart.setLabelsVisible(false);
        this.fileTypeChart.setPrefHeight(220);

        VBox layout = new VBox(14);
        layout.setPadding(new Insets(2));

        // Add Destination Bar
        labelField.setPromptText("Label (e.g. USB Passport 2TB)");
        pathField.setPromptText("Path (e.g. E:\\Backups or \\\\NAS\\Share\\Backups)");
        Button browseBtn = new Button("Browse...");
        browseBtn.setOnAction(e -> UiHelpers.chooseDirectory(root.getScene().getWindow(), "Select Destination Folder", pathField.getText())
                .ifPresent(p -> {
                    pathField.setText(p.toString());
                    typeCombo.setValue(ctx.getDestinationService().detectDestinationType(p));
                }));
        Button addBtn = new Button("Add / Validate Destination");
        addBtn.getStyleClass().add("primary-button");
        addBtn.setOnAction(e -> addDestination());
        Button refreshBtn = new Button("Check All Availability");
        refreshBtn.setOnAction(e -> refresh());
        Button removeBtn = new Button("Remove Selected");
        removeBtn.getStyleClass().add("danger-button");
        removeBtn.setOnAction(e -> removeSelected());

        HBox addRow = new HBox(8, labelField, pathField, browseBtn, typeCombo, addBtn);
        HBox.setHgrow(pathField, Priority.ALWAYS);

        destTable.setPrefHeight(200);
        destTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        TableColumn<StorageDestination, String> cLbl = new TableColumn<>("Label");
        cLbl.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getLabel()));
        TableColumn<StorageDestination, String> cTyp = new TableColumn<>("Type");
        cTyp.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getDestinationType().getDisplayName()));
        TableColumn<StorageDestination, String> cPath = new TableColumn<>("Path");
        cPath.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getPath()));
        TableColumn<StorageDestination, String> cStat = new TableColumn<>("Status");
        cStat.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().isAvailable() ? "ONLINE" : "OFFLINE / MISSING"));
        TableColumn<StorageDestination, String> cFree = new TableColumn<>("Free Space");
        cFree.setCellValueFactory(c -> new SimpleStringProperty(FormatUtils.formatBytes(c.getValue().getFreeBytes())));
        TableColumn<StorageDestination, String> cCap = new TableColumn<>("Total Capacity");
        cCap.setCellValueFactory(c -> new SimpleStringProperty(FormatUtils.formatBytes(c.getValue().getTotalBytes())));
        destTable.getColumns().addAll(cLbl, cTyp, cPath, cStat, cFree, cCap);

        VBox destCard = UiHelpers.createCard("Configured Backup Destinations",
                addRow, destTable, new HBox(8, refreshBtn, removeBtn));

        // Destination Switching Card
        Button switchBtn = new Button("Switch Job Destination");
        switchBtn.getStyleClass().add("success-button");
        switchBtn.setOnAction(e -> switchJobDestination());
        HBox switchRow = new HBox(10, new Label("Backup Job:"), switchJobCombo,
                new Label("New Destination:"), switchDestCombo, switchBtn);
        VBox switchCard = UiHelpers.createCard("Backup Destination Switching", switchRow);

        // Storage Analysis Dashboard
        HBox chartsRow = new HBox(14);
        VBox leftChart = UiHelpers.createCard("Storage by Backup Job (MB)", jobBarChart);
        VBox rightChart = UiHelpers.createCard("Storage by File Type", fileTypeChart);
        HBox.setHgrow(leftChart, Priority.ALWAYS);
        HBox.setHgrow(rightChart, Priority.ALWAYS);
        chartsRow.getChildren().addAll(leftChart, rightChart);

        largestSetsTable.setPrefHeight(165);
        largestSetsTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        TableColumn<BackupSession, String> lJob = new TableColumn<>("Job");
        lJob.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getJobName()));
        TableColumn<BackupSession, String> lType = new TableColumn<>("Type");
        lType.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getBackupType().name()));
        TableColumn<BackupSession, String> lSize = new TableColumn<>("Stored Size");
        lSize.setCellValueFactory(c -> new SimpleStringProperty(FormatUtils.formatBytes(c.getValue().getStoredBytes())));
        TableColumn<BackupSession, String> lDate = new TableColumn<>("Timestamp");
        lDate.setCellValueFactory(c -> new SimpleStringProperty(FormatUtils.formatTimestamp(c.getValue().getStartedAt())));
        largestSetsTable.getColumns().addAll(lJob, lType, lSize, lDate);

        Button previewCleanupAllBtn = new Button("Preview Global Retention Cleanup");
        previewCleanupAllBtn.setOnAction(e -> previewGlobalRetention(false));
        Button executeCleanupAllBtn = new Button("Run Retention Cleanup");
        executeCleanupAllBtn.getStyleClass().add("danger-button");
        executeCleanupAllBtn.setOnAction(e -> previewGlobalRetention(true));

        VBox analyticsCard = UiHelpers.createCard("Storage Utilization & Retention Analytics",
                analyticsSummaryLabel,
                chartsRow,
                new Label("Largest Backup Sets:"),
                largestSetsTable,
                new HBox(10, previewCleanupAllBtn, executeCleanupAllBtn),
                retentionEstimateLabel);

        layout.getChildren().addAll(destCard, switchCard, analyticsCard);
        this.root.setContent(layout);
        this.root.setFitToWidth(true);
    }

    public Node getView() {
        return root;
    }

    public void refresh() {
        var dests = ctx.getDestinationService().listAllAndRefresh();
        destTable.setItems(FXCollections.observableArrayList(dests));
        switchDestCombo.setItems(FXCollections.observableArrayList(dests));
        switchJobCombo.setItems(FXCollections.observableArrayList(ctx.getJobRepository().findAll()));

        StorageDestinationService.StorageSummary sum = ctx.getDestinationService().buildStorageSummary();
        analyticsSummaryLabel.setText(String.format(
                "Total Backup Storage Used: %s | Online Free Space: %s / %s | Completed Sessions: %d",
                FormatUtils.formatBytes(sum.totalBackupBytes()),
                FormatUtils.formatBytes(sum.availableDestinationBytes()),
                FormatUtils.formatBytes(sum.totalDestinationCapacityBytes()),
                sum.totalSessions()));

        XYChart.Series<String, Number> series = new XYChart.Series<>();
        for (Map.Entry<String, Long> e : sum.storageByJob().entrySet()) {
            series.getData().add(new XYChart.Data<>(e.getKey(), Math.max(0.01, e.getValue() / (1024.0 * 1024.0))));
        }
        jobBarChart.getData().setAll(series);

        fileTypeChart.getData().clear();
        for (Map.Entry<String, Long> e : sum.storageByFileType().entrySet()) {
            fileTypeChart.getData().add(new PieChart.Data(e.getKey(), e.getValue()));
        }
        largestSetsTable.setItems(FXCollections.observableArrayList(sum.largestSessions()));
    }

    private void addDestination() {
        String p = pathField.getText() == null ? "" : pathField.getText().trim();
        if (p.isEmpty()) {
            UiHelpers.showWarning(root.getScene().getWindow(), "Missing Path", "Specify a destination path.");
            return;
        }
        String lbl = labelField.getText() == null || labelField.getText().isBlank() ? p : labelField.getText().trim();
        StorageDestination d = ctx.getDestinationService().registerOrUpdateDestination(lbl, Path.of(p), typeCombo.getValue());
        refresh();
        if (!d.isAvailable()) {
            UiHelpers.showWarning(root.getScene().getWindow(), "Destination Unavailable",
                    "Destination saved, but currently unreachable or not writable: " + d.getPath());
        }
    }

    private void removeSelected() {
        StorageDestination d = destTable.getSelectionModel().getSelectedItem();
        if (d != null) {
            ctx.getDestinationService().deleteDestination(d.getId());
            refresh();
        }
    }

    private void switchJobDestination() {
        BackupJob job = switchJobCombo.getValue();
        StorageDestination dest = switchDestCombo.getValue();
        if (job == null || dest == null) {
            UiHelpers.showWarning(root.getScene().getWindow(), "Select Job & Destination", "Choose both a backup job and target destination.");
            return;
        }
        if (!dest.isAvailable()) {
            UiHelpers.showWarning(root.getScene().getWindow(), "Offline Destination", "Cannot switch to an offline/unwritable destination.");
            return;
        }
        job.setDestinationId(dest.getId());
        job.setDestinationPath(dest.getPath());
        ctx.getJobRepository().save(job);
        UiHelpers.showInfo(root.getScene().getWindow(), "Destination Switched",
                "Job '" + job.getName() + "' now points to: " + dest.getPath());
        mainController.refreshAllBackgroundAware();
    }

    private void previewGlobalRetention(boolean execute) {
        long now = System.currentTimeMillis();
        long totalReclaim = 0;
        int totalCandidates = 0;
        for (BackupJob job : ctx.getJobRepository().findAll()) {
            RetentionService.RetentionCleanupPreview prev = ctx.getRetentionService().previewCleanup(
                    job, job.getRetentionPolicy(), now);
            totalCandidates += prev.deletableSessions().size();
            totalReclaim += prev.estimatedReclaimBytes();
            if (execute && !prev.deletableSessions().isEmpty()) {
                if (UiHelpers.confirm(root.getScene().getWindow(), "Confirm Retention Cleanup",
                        "Clean up " + prev.deletableSessions().size() + " expired backup(s) for '" + job.getName() + "'?",
                        "Reclaimable backup storage: " + FormatUtils.formatBytes(prev.estimatedReclaimBytes())
                                + "\nLatest verified backup and chain bases remain protected.")) {
                    ctx.getRetentionService().executeCleanup(prev);
                }
            }
        }
        retentionEstimateLabel.setText(String.format(
                "Retention Estimate: %d expired session(s) eligible across all jobs (~%s reclaimable).",
                totalCandidates, FormatUtils.formatBytes(totalReclaim)));
        if (execute) {
            mainController.refreshAllBackgroundAware();
        }
    }
}
