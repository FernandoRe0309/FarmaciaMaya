package com.farmaciamaya;

import com.farmaciamaya.db.Database;
import com.farmaciamaya.model.User;
import com.farmaciamaya.service.BackupService;
import com.farmaciamaya.service.InventoryService;
import com.farmaciamaya.service.PurchaseService;
import com.farmaciamaya.service.ReportService;
import com.farmaciamaya.service.ReturnService;
import com.farmaciamaya.service.SalesService;
import com.farmaciamaya.service.UserService;
import com.farmaciamaya.ui.LoginView;
import com.farmaciamaya.ui.MainView;
import com.farmaciamaya.ui.SetupView;
import javafx.application.Application;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class App extends Application {

    private static final Logger LOG = Logger.getLogger(App.class.getName());
    /** Respaldos que se conservan; con uno por día, son unas dos semanas. */
    private static final int BACKUPS_TO_KEEP = 14;
    /** Al abrir la app se respalda si el último respaldo tiene más de este tiempo. */
    private static final Duration BACKUP_INTERVAL = Duration.ofHours(12);

    private Database db;
    private MainView.Services services;
    private Stage stage;

    @Override
    public void start(Stage stage) {
        this.stage = stage;
        Path dbFile = databasePath();
        db = Database.open(dbFile);
        services = new MainView.Services(
                new UserService(db),
                new InventoryService(db),
                new SalesService(db),
                new ReturnService(db),
                new PurchaseService(db),
                new ReportService(db),
                new BackupService(db, dbFile.toAbsolutePath().getParent().resolve("respaldos"), BACKUPS_TO_KEEP));
        backupQuietly(BACKUP_INTERVAL);

        Scene scene = new Scene(new StackPane(), 1200, 760);
        scene.getStylesheets().add(
                Objects.requireNonNull(App.class.getResource("/app.css")).toExternalForm());
        stage.setTitle("Farmacia Maya");
        stage.getIcons().add(new Image(
                Objects.requireNonNull(App.class.getResource("/icons/farmacia-maya.png")).toExternalForm()));
        stage.setMinWidth(1000);
        stage.setMinHeight(650);
        stage.setScene(scene);

        if (services.users().hasUsers()) {
            showLogin();
        } else {
            showSetup();
        }
        stage.show();
    }

    private void showSetup() {
        stage.getScene().setRoot(new SetupView(services.users(), this::showLogin));
    }

    private void showLogin() {
        stage.getScene().setRoot(new LoginView(services.users(), this::showMain));
    }

    private void showMain(User user) {
        stage.getScene().setRoot(new MainView(user, services, this::showLogin));
    }

    @Override
    public void stop() {
        if (db != null) {
            // Al cerrar se respalda si pasó al menos una hora, para guardar las ventas del día
            backupQuietly(Duration.ofHours(1));
            db.close();
        }
    }

    /** Un respaldo fallido nunca debe impedir vender: solo se registra el error. */
    private void backupQuietly(Duration maxAge) {
        try {
            services.backups().backupIfOlderThan(maxAge)
                    .ifPresent(file -> LOG.info("Respaldo creado: " + file));
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "No se pudo crear el respaldo automático", e);
        }
    }

    /** Se puede cambiar con -Dfarmacia.db=/ruta/archivo.db */
    private static Path databasePath() {
        String custom = System.getProperty("farmacia.db");
        if (custom != null && !custom.isBlank()) {
            return Path.of(custom);
        }
        return Path.of(System.getProperty("user.home"), ".farmacia-maya", "farmacia.db");
    }
}
