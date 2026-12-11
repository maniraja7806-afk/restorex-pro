package com.restorexpro.ui;

import com.restorexpro.app.AppContext;
import com.restorexpro.sync.ConflictStrategy;
import com.restorexpro.sync.SyncAction;
import com.restorexpro.sync.SyncItem;
import com.restorexpro.sync.SyncMode;
import com.restorexpro.sync.SyncPlan;
import com.restorexpro.sync.SyncReport;
import com.restorexpro.utils.FormatUtils;
import javafx.application.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.nio.file.Path;

/**
 * Folder synchronization UI with diff preview, conflict detection, and safe resolution controls.
 */
public class SyncView {

    private final AppContext ctx;
    private final MainController mainController;

    private final TextField syncNameField = new TextField("Folder Sync");
    private final TextField sourceField = new TextField();
    private final TextField targetField = new TextField();
    private final ComboBox<SyncMode> modeCombo = new ComboBox<>(FXCollections.observableArrayList(SyncMode.values()));
    private final ComboBox<ConflictStrategy> conflictCombo = new ComboBox<>(FXCollections.observableArrayList(ConflictStrategy.values()));
    private final TextField excludeField = new TextField("*.tmp, *.bak");
    private final TableView<SyncItem> previewTable = new TableView<>();
    private final Label summaryLabel = new Label("Configure source and destination folders and click 'Analyze & Preview'.");

    private SyncPlan currentPlan;
    private final VBox root = new VBox(14);

    public SyncView(AppContext ctx, MainController mainController) {
        this.ctx = ctx;
        this.mainController = mainController;

        root.setPadding(new Insets(2));
        modeCombo.setValue(SyncMode.ONE_WAY);
        conflictCombo.setValue(ConflictStrategy.SKIP_CONFLICTS);

        Button browseSrc = new Button("Browse...");
        browseSrc.setOnAction(e -> UiHelpers.chooseDirectory(root.getScene().getWindow(), "Select Source Folder", sourceField.getText())
                .ifPresent(p -> sourceField.setText(p.toString())));
        Button browseDst = new Button("Browse...");
        browseDst.setOnAction(e -> UiHelpers.chooseDirectory(root.getScene().getWindow(), "Select Target Folder", targetField.getText())
                .ifPresent(p -> targetField.setText(p.toString())));

        HBox srcRow = new HBox(8, sourceField, browseSrc);
        HBox.setHgrow(sourceField, Priority.ALWAYS);
        HBox dstRow = new HBox(8, targetField, browseDst);
        HBox.setHgrow(targetField, Priority.ALWAYS);

        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(10);
        grid.addRow(0, new Label("Sync Name:"), syncNameField, new Label("Mode:"), modeCombo);
        grid.addRow(1, new Label("Source Folder:"), srcRow, new Label("Conflict Policy:"), conflictCombo);
        grid.addRow(2, new Label("Target Folder:"), dstRow, new Label("Exclude Patterns:"), excludeField);
        GridPane.setHgrow(srcRow, Priority.ALWAYS);
        GridPane.setHgrow(dstRow, Priority.ALWAYS);

        Button analyzeBtn = new Button("Analyze & Preview Operations");
        analyzeBtn.getStyleClass().add("primary-button");
        analyzeBtn.setOnAction(e -> analyzeSync());

        Button executeBtn = new Button("Execute Synchronization");
        executeBtn.getStyleClass().add("success-button");
        executeBtn.setOnAction(e -> executeSync());

        VBox configCard = UiHelpers.createCard("Synchronization Setup",
                grid,
                new HBox(10, analyzeBtn, executeBtn),
                summaryLabel);

        previewTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        TableColumn<SyncItem, String> cPath = new TableColumn<>("Relative Path");
        cPath.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getRelativePath()));
        TableColumn<SyncItem, String> cAct = new TableColumn<>("Proposed Action");
        cAct.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getProposedAction().getDisplayName()));
        TableColumn<SyncItem, String> cSrc = new TableColumn<>("Source Size");
        cSrc.setCellValueFactory(c -> new SimpleStringProperty(FormatUtils.formatBytes(c.getValue().getSourceSize())));
        TableColumn<SyncItem, String> cDst = new TableColumn<>("Target Size");
        cDst.setCellValueFactory(c -> new SimpleStringProperty(FormatUtils.formatBytes(c.getValue().getTargetSize())));
        TableColumn<SyncItem, String> cRes = new TableColumn<>("Conflict Strategy");
        cRes.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().getResolvedStrategy() != null ? c.getValue().getResolvedStrategy().getDisplayName() : "-"));
        TableColumn<SyncItem, String> cReason = new TableColumn<>("Reason / Metadata");
        cReason.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getReason()));
        previewTable.getColumns().addAll(cPath, cAct, cSrc, cDst, cRes, cReason);

        ContextMenu menu = new ContextMenu();
        for (ConflictStrategy strategy : ConflictStrategy.values()) {
            MenuItem mi = new MenuItem("Set Conflict Resolution: " + strategy.getDisplayName());
            mi.setOnAction(e -> {
                SyncItem sel = previewTable.getSelectionModel().getSelectedItem();
                if (sel != null && sel.getProposedAction() == SyncAction.CONFLICT) {
                    sel.setResolvedStrategy(strategy);
                    previewTable.refresh();
                }
            });
            menu.getItems().add(mi);
        }
        previewTable.setContextMenu(menu);

        VBox tableCard = UiHelpers.createCard("Proposed Sync Operations Preview", previewTable);
        VBox.setVgrow(previewTable, Priority.ALWAYS);
        VBox.setVgrow(tableCard, Priority.ALWAYS);

        root.getChildren().addAll(configCard, tableCard);
    }

    public Node getView() {
        return root;
    }

    public void refresh() {
        // Nothing destructive to auto-reload
    }

    private void analyzeSync() {
        String src = sourceField.getText() == null ? "" : sourceField.getText().trim();
        String dst = targetField.getText() == null ? "" : targetField.getText().trim();
        if (src.isEmpty() || dst.isEmpty()) {
            UiHelpers.showWarning(root.getScene().getWindow(), "Missing Paths", "Select both Source and Target folders.");
            return;
        }
        summaryLabel.setText("Analyzing files and computing SHA-256 hashes...");
        ctx.getBackgroundExecutor().submit(() -> {
            try {
                SyncPlan plan = ctx.getSyncEngine().buildPlan(
                        syncNameField.getText(), Path.of(src), Path.of(dst), modeCombo.getValue(), excludeField.getText());
                Platform.runLater(() -> {
                    currentPlan = plan;
                    previewTable.setItems(FXCollections.observableArrayList(plan.getItems()));
                    summaryLabel.setText(String.format(
                            "Preview Ready | Copy->Target: %d | Update->Target: %d | Copy->Source: %d | Delete: %d | Conflicts: %d | Unchanged: %d",
                            plan.countByAction(SyncAction.COPY_TO_TARGET),
                            plan.countByAction(SyncAction.UPDATE_TARGET),
                            plan.countByAction(SyncAction.COPY_TO_SOURCE),
                            plan.countByAction(SyncAction.DELETE_TARGET),
                            plan.countByAction(SyncAction.CONFLICT),
                            plan.countByAction(SyncAction.UNCHANGED)));
                });
            } catch (Exception ex) {
                Platform.runLater(() -> UiHelpers.showError(root.getScene().getWindow(), "Sync Analysis Error", ex.getMessage()));
            }
        });
    }

    private void executeSync() {
        if (currentPlan == null) {
            UiHelpers.showWarning(root.getScene().getWindow(), "Analyze First", "Click 'Analyze & Preview Operations' before executing.");
            return;
        }
        if (currentPlan.getMode() == SyncMode.MIRROR && currentPlan.countByAction(SyncAction.DELETE_TARGET) > 0) {
            if (!UiHelpers.confirm(root.getScene().getWindow(), "Confirm Mirror Deletions",
                    "Mirror mode will delete " + currentPlan.countByAction(SyncAction.DELETE_TARGET) + " extra file(s) in Target.",
                    "Proceed with synchronization?")) {
                return;
            }
        }
        summaryLabel.setText("Executing synchronization...");
        ctx.getBackgroundExecutor().submit(() -> {
            SyncReport report = ctx.getSyncEngine().executePlan(currentPlan, conflictCombo.getValue());
            Platform.runLater(() -> {
                String msg = String.format(
                        "Sync %s | Copied: %d | Updated: %d | Deleted: %d | Conflicts: %d (Unresolved: %d)",
                        report.getStatus(), report.getFilesCopied(), report.getFilesUpdated(),
                        report.getFilesDeleted(), report.getConflictsDetected(), report.getConflictsUnresolved());
                summaryLabel.setText(msg);
                mainController.refreshAllBackgroundAware();
                UiHelpers.showInfo(root.getScene().getWindow(), "Synchronization Report", msg);
            });
        });
    }
}
