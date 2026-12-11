package com.restorexpro.tests;

import com.restorexpro.app.AppContext;
import com.restorexpro.backup.BackupJob;
import com.restorexpro.backup.BackupSession;
import com.restorexpro.backup.BackupType;
import com.restorexpro.ui.MainController;
import javafx.animation.PauseTransition;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.embed.swing.SwingFXUtils;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.image.WritableImage;
import javafx.stage.Stage;
import javafx.util.Duration;

import javax.imageio.ImageIO;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Generates real sample backup artifacts in sample-data/ and captures live JavaFX screenshots into docs/screenshots/.
 */
public class ScreenshotGenerator {

    public static class FxApp extends Application {
        private static final Path ROOT = Path.of("").toAbsolutePath();

        @Override
        public void start(Stage stage) throws Exception {
            Path sampleDb = ROOT.resolve("sample-data/sample-catalog.db");
            Path sampleSrc = ROOT.resolve("sample-data/source-documents");
            Path sampleDest = ROOT.resolve("sample-data/sample-backups");
            Path shotsDir = ROOT.resolve("docs/screenshots");
            Files.createDirectories(sampleDest);
            Files.createDirectories(shotsDir);

            AppContext ctx = new AppContext(sampleDb, ROOT.resolve("target/sample-temp"));
            var appSettings = ctx.getSettingsService().getSettings();
            appSettings.setTempDirectory(ROOT.resolve("target/sample-temp").toString());
            appSettings.setDefaultBackupDirectory(sampleDest.toString());
            appSettings.setThemeMode(com.restorexpro.settings.AppSettings.ThemeMode.DARK);
            ctx.getSettingsService().save(appSettings);

            if (ctx.getJobRepository().findAll().isEmpty()) {
                BackupJob job = new BackupJob();
                job.setName("Sample Documents Backup");
                job.setSourcePaths(List.of(sampleSrc.toString()));
                job.setDestinationPath(sampleDest.toString());
                job.setBackupType(BackupType.FULL);
                job.setCompressionEnabled(true);
                job.setCompressionLevel(6);
                job.setVerifyAfterBackup(true);
                ctx.getJobRepository().save(job);
                ctx.getDestinationService().registerOrUpdateDestination("Sample Local Vault", sampleDest, null);
                BackupSession s = ctx.getBackupEngine().executeBackup(job, BackupType.FULL, null, null, null);
                ctx.getIntegrityChecker().verifySession(s, null);
            }

            FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/main.fxml"));
            Parent root = loader.load();
            Scene scene = new Scene(root, 1360, 860);
            MainController controller = loader.getController();
            controller.init(ctx, scene);

            stage.setTitle("RestoreX Pro");
            stage.setScene(scene);
            stage.show();

            List<Runnable> steps = List.of(
                    () -> captureQuiet(scene, shotsDir.resolve("01-overview-dark.png")),
                    controller::showBackupCenter,
                    () -> captureQuiet(scene, shotsDir.resolve("02-backup-center.png")),
                    controller::showRestoreCenter,
                    () -> captureQuiet(scene, shotsDir.resolve("03-restore-center.png")),
                    controller::showSync,
                    () -> captureQuiet(scene, shotsDir.resolve("04-file-sync.png")),
                    controller::showDestinations,
                    () -> captureQuiet(scene, shotsDir.resolve("05-storage-destinations.png")),
                    controller::showIntegrity,
                    () -> captureQuiet(scene, shotsDir.resolve("06-integrity-checker.png")),
                    () -> {
                        controller.showOverview();
                        controller.toggleTheme();
                    },
                    () -> captureQuiet(scene, shotsDir.resolve("07-overview-light.png")),
                    () -> {
                        ctx.close();
                        Platform.exit();
                    }
            );
            runSequence(steps, 0);
        }

        private void runSequence(List<Runnable> steps, int idx) {
            if (idx >= steps.size()) {
                return;
            }
            PauseTransition pt = new PauseTransition(Duration.millis(120));
            pt.setOnFinished(e -> {
                steps.get(idx).run();
                runSequence(steps, idx + 1);
            });
            pt.play();
        }

        private void captureQuiet(Scene scene, Path out) {
            try {
                WritableImage img = scene.snapshot(null);
                ImageIO.write(SwingFXUtils.fromFXImage(img, null), "png", out.toFile());
            } catch (Exception ex) {
                ex.printStackTrace();
            }
        }
    }

    public static void main(String[] args) {
        Application.launch(FxApp.class, args);
    }
}
