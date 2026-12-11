package com.restorexpro.ui;

import com.restorexpro.backup.BackedUpFileMetadata;
import com.restorexpro.restore.ConflictResolution;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Window;

import java.io.File;
import java.nio.file.Path;
import java.util.Optional;

/**
 * Shared JavaFX dialog, card, and chooser utilities.
 */
public final class UiHelpers {

    private UiHelpers() {
    }

    public static VBox createMetricCard(String title, Label valueLabel, String hint) {
        VBox box = new VBox(6);
        box.getStyleClass().add("metric-card");
        Label t = new Label(title);
        t.getStyleClass().add("metric-label");
        valueLabel.getStyleClass().add("metric-value");
        Label h = new Label(hint);
        h.getStyleClass().add("metric-hint");
        box.getChildren().addAll(t, valueLabel, h);
        return box;
    }

    public static VBox createCard(String title, Node... content) {
        VBox box = new VBox(10);
        box.getStyleClass().add("card");
        if (title != null && !title.isBlank()) {
            Label l = new Label(title);
            l.getStyleClass().add("section-title");
            box.getChildren().add(l);
        }
        box.getChildren().addAll(content);
        VBox.setVgrow(box, Priority.SOMETIMES);
        return box;
    }

    public static void showInfo(Window owner, String title, String msg) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION, msg, ButtonType.OK);
        alert.initOwner(owner);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.showAndWait();
    }

    public static void showWarning(Window owner, String title, String msg) {
        Alert alert = new Alert(Alert.AlertType.WARNING, msg, ButtonType.OK);
        alert.initOwner(owner);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.showAndWait();
    }

    public static void showError(Window owner, String title, String msg) {
        Alert alert = new Alert(Alert.AlertType.ERROR, msg, ButtonType.OK);
        alert.initOwner(owner);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.showAndWait();
    }

    public static boolean confirm(Window owner, String title, String header, String body) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION, body, ButtonType.OK, ButtonType.CANCEL);
        alert.initOwner(owner);
        alert.setTitle(title);
        alert.setHeaderText(header);
        return alert.showAndWait().filter(b -> b == ButtonType.OK).isPresent();
    }

    public static Optional<char[]> promptPassword(Window owner, String title, String promptText) {
        Dialog<char[]> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.setTitle(title);
        dialog.setHeaderText(promptText);

        ButtonType okBtn = new ButtonType("Unlock", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(okBtn, ButtonType.CANCEL);

        PasswordField pf = new PasswordField();
        pf.setPromptText("Enter backup encryption password");
        VBox box = new VBox(10, new Label("Password:"), pf);
        box.setPadding(new Insets(12));
        dialog.getDialogPane().setContent(box);

        dialog.setResultConverter(btn -> btn == okBtn ? pf.getText().toCharArray() : null);
        return dialog.showAndWait();
    }

    public static ConflictResolution promptFileConflict(Window owner, Path existingTarget, BackedUpFileMetadata incoming) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.initOwner(owner);
        alert.setTitle("Restore File Conflict");
        alert.setHeaderText("Target file already exists: " + existingTarget.getFileName());
        alert.setContentText("Path: " + existingTarget + "\nIncoming size: " + incoming.getFileSize() + " bytes\nChoose how to resolve this conflict:");

        ButtonType overwrite = new ButtonType("Overwrite");
        ButtonType rename = new ButtonType("Keep Both (Rename)");
        ButtonType skip = new ButtonType("Skip", ButtonBar.ButtonData.CANCEL_CLOSE);
        alert.getButtonTypes().setAll(overwrite, rename, skip);

        Optional<ButtonType> res = alert.showAndWait();
        if (res.isPresent()) {
            if (res.get() == overwrite) {
                return ConflictResolution.OVERWRITE;
            }
            if (res.get() == rename) {
                return ConflictResolution.RENAME;
            }
        }
        return ConflictResolution.SKIP;
    }

    public static Optional<Path> chooseDirectory(Window owner, String title, String initialDir) {
        DirectoryChooser dc = new DirectoryChooser();
        dc.setTitle(title);
        if (initialDir != null && !initialDir.isBlank()) {
            File f = new File(initialDir);
            if (f.exists() && f.isDirectory()) {
                dc.setInitialDirectory(f);
            }
        }
        File chosen = dc.showDialog(owner);
        return chosen == null ? Optional.empty() : Optional.of(chosen.toPath());
    }

    public static Optional<Path> chooseSaveFile(Window owner, String title, String initialName, String desc, String extPattern) {
        FileChooser fc = new FileChooser();
        fc.setTitle(title);
        fc.setInitialFileName(initialName);
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter(desc, extPattern));
        File chosen = fc.showSaveDialog(owner);
        return chosen == null ? Optional.empty() : Optional.of(chosen.toPath());
    }
}
