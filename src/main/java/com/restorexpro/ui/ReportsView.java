package com.restorexpro.ui;

import com.restorexpro.app.AppContext;
import com.restorexpro.reports.ReportService;
import com.restorexpro.utils.FormatUtils;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/**
 * Operational report viewer and CSV / JSON / PDF exporter.
 */
public class ReportsView {

    private final AppContext ctx;

    private final ComboBox<ReportService.ReportCategory> categoryCombo = new ComboBox<>(
            FXCollections.observableArrayList(ReportService.ReportCategory.values()));
    private final TableView<List<String>> reportTable = new TableView<>();
    private final Label metaLabel = new Label("Select a report category and click 'Generate Report'.");
    private ReportService.GeneratedReport currentReport;

    private final VBox root = new VBox(12);

    public ReportsView(AppContext ctx) {
        this.ctx = ctx;
        root.setPadding(new Insets(2));

        categoryCombo.setValue(ReportService.ReportCategory.BACKUP_HISTORY);
        categoryCombo.setOnAction(e -> generate());

        Button genBtn = new Button("Generate Report");
        genBtn.getStyleClass().add("primary-button");
        genBtn.setOnAction(e -> generate());

        Button csvBtn = new Button("Export CSV");
        csvBtn.setOnAction(e -> export("CSV", "csv"));
        Button jsonBtn = new Button("Export JSON");
        jsonBtn.setOnAction(e -> export("JSON", "json"));
        Button pdfBtn = new Button("Export PDF");
        pdfBtn.getStyleClass().add("success-button");
        pdfBtn.setOnAction(e -> export("PDF", "pdf"));

        HBox toolbar = new HBox(10, new Label("Report Type:"), categoryCombo, genBtn, csvBtn, jsonBtn, pdfBtn);
        reportTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);

        VBox card = UiHelpers.createCard("Report Generator & Export", toolbar, metaLabel, reportTable);
        VBox.setVgrow(reportTable, Priority.ALWAYS);
        VBox.setVgrow(card, Priority.ALWAYS);
        root.getChildren().add(card);
    }

    public Node getView() {
        return root;
    }

    public void refresh() {
        generate();
    }

    private void generate() {
        ReportService.ReportCategory cat = categoryCombo.getValue();
        currentReport = ctx.getReportService().generate(cat);

        reportTable.getColumns().clear();
        for (int i = 0; i < currentReport.headers().size(); i++) {
            final int colIdx = i;
            TableColumn<List<String>, String> col = new TableColumn<>(currentReport.headers().get(i));
            col.setCellValueFactory(c -> {
                List<String> row = c.getValue();
                return new SimpleStringProperty(colIdx < row.size() ? row.get(colIdx) : "");
            });
            reportTable.getColumns().add(col);
        }
        reportTable.setItems(FXCollections.observableArrayList(currentReport.rows()));
        metaLabel.setText(String.format("%s | Generated: %s | Records: %d",
                cat.getTitle(), FormatUtils.formatTimestamp(currentReport.generatedAt()), currentReport.rows().size()));
    }

    private void export(String formatName, String ext) {
        if (currentReport == null) {
            generate();
        }
        String fileName = "restorex_" + currentReport.category().name().toLowerCase() + "." + ext;
        Optional<Path> target = UiHelpers.chooseSaveFile(root.getScene().getWindow(),
                "Export " + formatName + " Report", fileName, formatName + " Files (*." + ext + ")", "*." + ext);
        if (target.isEmpty()) {
            return;
        }
        try {
            switch (ext) {
                case "csv" -> ctx.getReportService().exportCsv(currentReport, target.get());
                case "json" -> ctx.getReportService().exportJson(currentReport, target.get());
                case "pdf" -> ctx.getReportService().exportPdf(currentReport, target.get());
                default -> {
                }
            }
            UiHelpers.showInfo(root.getScene().getWindow(), "Report Exported",
                    formatName + " report saved to:\n" + target.get());
        } catch (Exception ex) {
            UiHelpers.showError(root.getScene().getWindow(), "Export Failed", ex.getMessage());
        }
    }
}
