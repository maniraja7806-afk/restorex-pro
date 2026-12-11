package com.restorexpro.ui;

import com.restorexpro.app.AppContext;
import com.restorexpro.backup.BackupJob;
import com.restorexpro.scheduler.BackupSchedule;
import com.restorexpro.scheduler.MissedJobPolicy;
import com.restorexpro.scheduler.ScheduleFrequency;
import com.restorexpro.scheduler.SchedulerService;
import com.restorexpro.utils.FormatUtils;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.util.ArrayList;
import java.util.List;

/**
 * Backup schedule manager, missed-job policy editor, and Windows Task Scheduler integration.
 */
public class SchedulerView {

    private final AppContext ctx;

    private final ComboBox<BackupJob> jobCombo = new ComboBox<>();
    private final ComboBox<ScheduleFrequency> frequencyCombo = new ComboBox<>(
            FXCollections.observableArrayList(ScheduleFrequency.values()));
    private final TextField startTimeField = new TextField("02:00");
    private final TextField runDateField = new TextField("2026-12-12");
    private final Spinner<Integer> domSpinner = new Spinner<>(1, 28, 1);
    private final Spinner<Integer> intervalSpinner = new Spinner<>(1, 1440, 60);
    private final ComboBox<MissedJobPolicy> missedPolicyCombo = new ComboBox<>(
            FXCollections.observableArrayList(MissedJobPolicy.values()));
    private final CheckBox enabledCheck = new CheckBox("Schedule Enabled");

    private final CheckBox monCheck = new CheckBox("MON");
    private final CheckBox tueCheck = new CheckBox("TUE");
    private final CheckBox wedCheck = new CheckBox("WED");
    private final CheckBox thuCheck = new CheckBox("THU");
    private final CheckBox friCheck = new CheckBox("FRI");
    private final CheckBox satCheck = new CheckBox("SAT");
    private final CheckBox sunCheck = new CheckBox("SUN");

    private final TableView<BackupSchedule> schedulesTable = new TableView<>();

    private final VBox root = new VBox(12);

    public SchedulerView(AppContext ctx) {
        this.ctx = ctx;
        root.setPadding(new Insets(2));

        Label honestyBanner = new Label(
                "Note: In-app schedules execute automatically while RestoreX Pro is running. "
                        + "If closed, missed jobs are detected on next launch according to your Missed-Job Policy. "
                        + "For unattended background execution when closed, use 'Register in Windows Task Scheduler' (requires standard user permissions for your account, or elevation for SYSTEM tasks).");
        honestyBanner.getStyleClass().add("warning-banner");
        honestyBanner.setWrapText(true);

        frequencyCombo.setValue(ScheduleFrequency.DAILY);
        missedPolicyCombo.setValue(MissedJobPolicy.RUN_IMMEDIATELY);
        enabledCheck.setSelected(true);
        monCheck.setSelected(true);
        wedCheck.setSelected(true);
        friCheck.setSelected(true);

        HBox daysRow = new HBox(8, monCheck, tueCheck, wedCheck, thuCheck, friCheck, satCheck, sunCheck);

        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(10);
        grid.addRow(0, new Label("Backup Job:"), jobCombo, new Label("Frequency:"), frequencyCombo);
        grid.addRow(1, new Label("Start Time (HH:mm):"), startTimeField, new Label("One-Time Date (YYYY-MM-DD):"), runDateField);
        grid.addRow(2, new Label("Day of Month (1-28):"), domSpinner, new Label("Custom Interval (mins):"), intervalSpinner);
        grid.addRow(3, new Label("Missed-Job Policy:"), missedPolicyCombo, enabledCheck);
        grid.add(new Label("Weekly Days:"), 0, 4);
        grid.add(daysRow, 1, 4, 3, 1);

        Button saveBtn = new Button("Create / Save Schedule");
        saveBtn.getStyleClass().add("primary-button");
        saveBtn.setOnAction(e -> createSchedule());

        Button toggleBtn = new Button("Enable / Disable Selected");
        toggleBtn.setOnAction(e -> toggleSelected());

        Button winTaskBtn = new Button("Register in Windows Task Scheduler");
        winTaskBtn.getStyleClass().add("success-button");
        winTaskBtn.setOnAction(e -> registerWindowsTask());

        Button deleteBtn = new Button("Delete Schedule");
        deleteBtn.getStyleClass().add("danger-button");
        deleteBtn.setOnAction(e -> deleteSelected());

        schedulesTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        TableColumn<BackupSchedule, String> cJob = new TableColumn<>("Job");
        cJob.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getJobName()));
        TableColumn<BackupSchedule, String> cFreq = new TableColumn<>("Frequency");
        cFreq.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getFrequency().getDisplayName()));
        TableColumn<BackupSchedule, String> cTime = new TableColumn<>("Time / Days");
        cTime.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().getStartTime() + (c.getValue().getFrequency() == ScheduleFrequency.WEEKLY
                        ? " (" + c.getValue().getDaysOfWeek() + ")" : "")));
        TableColumn<BackupSchedule, String> cEn = new TableColumn<>("Enabled");
        cEn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().isEnabled() ? "Active" : "Paused"));
        TableColumn<BackupSchedule, String> cNext = new TableColumn<>("Next Run");
        cNext.setCellValueFactory(c -> new SimpleStringProperty(FormatUtils.formatTimestamp(c.getValue().getNextRunAt())));
        TableColumn<BackupSchedule, String> cLast = new TableColumn<>("Last Run / Status");
        cLast.setCellValueFactory(c -> new SimpleStringProperty(
                FormatUtils.formatTimestamp(c.getValue().getLastRunAt()) + " (" + c.getValue().getLastStatus() + ")"));
        TableColumn<BackupSchedule, String> cTask = new TableColumn<>("Windows Task");
        cTask.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().getWindowsTaskName() != null ? c.getValue().getWindowsTaskName() : "In-App Only"));
        schedulesTable.getColumns().addAll(cJob, cFreq, cTime, cEn, cNext, cLast, cTask);

        VBox tableCard = UiHelpers.createCard("Configured Schedules", schedulesTable);
        VBox.setVgrow(schedulesTable, Priority.ALWAYS);
        VBox.setVgrow(tableCard, Priority.ALWAYS);

        root.getChildren().addAll(
                honestyBanner,
                UiHelpers.createCard("Schedule Configuration", grid, new HBox(10, saveBtn, toggleBtn, winTaskBtn, deleteBtn)),
                tableCard
        );
    }

    public Node getView() {
        return root;
    }

    public void refresh() {
        jobCombo.setItems(FXCollections.observableArrayList(ctx.getJobRepository().findAll()));
        if (!jobCombo.getItems().isEmpty() && jobCombo.getValue() == null) {
            jobCombo.getSelectionModel().selectFirst();
        }
        schedulesTable.setItems(FXCollections.observableArrayList(ctx.getSchedulerService().listSchedules()));
    }

    private void createSchedule() {
        BackupJob job = jobCombo.getValue();
        if (job == null) {
            UiHelpers.showWarning(root.getScene().getWindow(), "No Job", "Create a backup job in Backup Center first.");
            return;
        }
        BackupSchedule s = new BackupSchedule();
        s.setJobId(job.getId());
        s.setJobName(job.getName());
        s.setFrequency(frequencyCombo.getValue());
        s.setStartTime(startTimeField.getText().trim());
        s.setRunDate(runDateField.getText().trim());
        s.setDayOfMonth(domSpinner.getValue());
        s.setIntervalMinutes(intervalSpinner.getValue());
        s.setMissedPolicy(missedPolicyCombo.getValue());
        s.setEnabled(enabledCheck.isSelected());
        s.setDaysOfWeek(collectSelectedDays());
        ctx.getSchedulerService().saveSchedule(s);
        refresh();
        UiHelpers.showInfo(root.getScene().getWindow(), "Schedule Saved",
                "Next scheduled run: " + FormatUtils.formatTimestamp(s.getNextRunAt()));
    }

    private void toggleSelected() {
        BackupSchedule s = schedulesTable.getSelectionModel().getSelectedItem();
        if (s != null) {
            s.setEnabled(!s.isEnabled());
            ctx.getSchedulerService().saveSchedule(s);
            refresh();
        }
    }

    private void deleteSelected() {
        BackupSchedule s = schedulesTable.getSelectionModel().getSelectedItem();
        if (s != null) {
            ctx.getSchedulerService().deleteSchedule(s.getId());
            refresh();
        }
    }

    private void registerWindowsTask() {
        BackupSchedule s = schedulesTable.getSelectionModel().getSelectedItem();
        if (s == null) {
            UiHelpers.showWarning(root.getScene().getWindow(), "Select Schedule", "Select a schedule first.");
            return;
        }
        String exePath = ProcessHandle.current().info().command().orElse("RestoreXPro.exe");
        SchedulerService.WindowsTaskResult preview = ctx.getSchedulerService().registerWindowsTask(s, exePath, true);
        if (UiHelpers.confirm(root.getScene().getWindow(), "Windows Task Scheduler Integration",
                "Register scheduled task with Windows schtasks.exe?",
                "Command:\n" + preview.command() + "\n\nNote: Uses current Windows user account permissions.")) {
            SchedulerService.WindowsTaskResult res = ctx.getSchedulerService().registerWindowsTask(s, exePath, false);
            refresh();
            UiHelpers.showInfo(root.getScene().getWindow(),
                    res.success() ? "Windows Task Registered" : "Registration Info",
                    res.output() + "\n\nCommand:\n" + res.command());
        }
    }

    private String collectSelectedDays() {
        List<String> days = new ArrayList<>();
        if (monCheck.isSelected()) days.add("MON");
        if (tueCheck.isSelected()) days.add("TUE");
        if (wedCheck.isSelected()) days.add("WED");
        if (thuCheck.isSelected()) days.add("THU");
        if (friCheck.isSelected()) days.add("FRI");
        if (satCheck.isSelected()) days.add("SAT");
        if (sunCheck.isSelected()) days.add("SUN");
        return String.join(",", days);
    }
}
