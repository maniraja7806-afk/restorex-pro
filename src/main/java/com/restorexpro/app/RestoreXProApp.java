package com.restorexpro.app;

import com.restorexpro.backup.BackupJob;
import com.restorexpro.backup.BackupSession;
import com.restorexpro.backup.BackupSessionStatus;
import com.restorexpro.ui.MainController;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Optional;

/**
 * Main JavaFX application entry point for RestoreX Pro.
 */
public class RestoreXProApp extends Application {

    private static final Logger LOG = LoggerFactory.getLogger(RestoreXProApp.class);

    private AppContext appContext;

    @Override
    public void start(Stage primaryStage) throws Exception {
        this.appContext = new AppContext();
        int recovered = appContext.getBackupEngine().recoverInterruptedSessions();
        if (recovered > 0) {
            LOG.info("Recovered {} interrupted sessions at startup", recovered);
        }

        FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/main.fxml"));
        Parent root = loader.load();
        Scene scene = new Scene(root, 1360, 860);

        MainController controller = loader.getController();
        controller.init(appContext, scene);

        appContext.getSchedulerService().start();

        primaryStage.setTitle("RestoreX Pro — Windows Backup, Recovery & Sync Suite");
        primaryStage.setMinWidth(1060);
        primaryStage.setMinHeight(700);
        primaryStage.setScene(scene);
        primaryStage.show();
    }

    @Override
    public void stop() {
        if (appContext != null) {
            appContext.close();
        }
    }

    /**
     * Supports headless CLI execution for Windows Task Scheduler (--run-job=<jobId>) or normal GUI launch.
     */
    public static void main(String[] args) {
        for (String arg : args) {
            if (arg.startsWith("--run-job=")) {
                String jobId = arg.substring("--run-job=".length()).trim();
                runHeadlessJob(jobId);
                return;
            }
        }
        launch(args);
    }

    private static void runHeadlessJob(String jobId) {
        try (AppContext ctx = new AppContext()) {
            ctx.getBackupEngine().recoverInterruptedSessions();
            Optional<BackupJob> jobOpt = ctx.getJobRepository().findById(jobId);
            if (jobOpt.isEmpty()) {
                LOG.error("Scheduled job not found: {}", jobId);
                System.exit(2);
                return;
            }
            BackupJob job = jobOpt.get();
            if (job.isEncryptionEnabled()) {
                LOG.error("Cannot run encrypted job '{}' unattended without interactive password.", job.getName());
                System.exit(3);
                return;
            }
            BackupSession session = ctx.getBackupEngine().executeBackup(job, job.getBackupType(), null, null, null);
            System.exit(session.getStatus() == BackupSessionStatus.COMPLETED ? 0 : 1);
        }
    }
}
