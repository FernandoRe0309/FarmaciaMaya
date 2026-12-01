package com.farmaciamaya.ui;

import com.farmaciamaya.service.AppException;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;

import java.util.logging.Level;
import java.util.logging.Logger;

final class Dialogs {

    private static final Logger LOG = Logger.getLogger(Dialogs.class.getName());

    private Dialogs() {
    }

    static void error(String message) {
        show(Alert.AlertType.ERROR, "Error", message);
    }

    static void info(String title, String message) {
        show(Alert.AlertType.INFORMATION, title, message);
    }

    static boolean confirm(String message) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION, message, ButtonType.YES, ButtonType.NO);
        alert.setTitle("Confirmar");
        alert.setHeaderText(null);
        return alert.showAndWait().orElse(ButtonType.NO) == ButtonType.YES;
    }

    /** Ejecuta una acción y muestra los errores al usuario en vez de dejar que la app falle. */
    static void guard(Runnable action) {
        try {
            action.run();
        } catch (AppException | IllegalArgumentException e) {
            error(e.getMessage());
        } catch (RuntimeException e) {
            LOG.log(Level.SEVERE, "Error inesperado", e);
            error("Ocurrió un error inesperado:\n" + e.getMessage());
        }
    }

    private static void show(Alert.AlertType type, String title, String message) {
        Alert alert = new Alert(type, message, ButtonType.OK);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.showAndWait();
    }
}
