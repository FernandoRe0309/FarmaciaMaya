package com.farmaciamaya;

import com.farmaciamaya.db.Database;
import com.farmaciamaya.model.User;
import com.farmaciamaya.service.InventoryService;
import com.farmaciamaya.service.SalesService;
import com.farmaciamaya.service.UserService;
import com.farmaciamaya.ui.LoginView;
import com.farmaciamaya.ui.MainView;
import com.farmaciamaya.ui.SetupView;
import javafx.application.Application;
import javafx.scene.Scene;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;

import java.nio.file.Path;
import java.util.Objects;

public final class App extends Application {

    private Database db;
    private UserService users;
    private InventoryService inventory;
    private SalesService sales;
    private Stage stage;

    @Override
    public void start(Stage stage) {
        this.stage = stage;
        db = Database.open(databasePath());
        users = new UserService(db);
        inventory = new InventoryService(db);
        sales = new SalesService(db);

        Scene scene = new Scene(new StackPane(), 1200, 760);
        scene.getStylesheets().add(
                Objects.requireNonNull(App.class.getResource("/app.css")).toExternalForm());
        stage.setTitle("Farmacia Maya");
        stage.setMinWidth(1000);
        stage.setMinHeight(650);
        stage.setScene(scene);

        if (users.hasUsers()) {
            showLogin();
        } else {
            showSetup();
        }
        stage.show();
    }

    private void showSetup() {
        stage.getScene().setRoot(new SetupView(users, this::showLogin));
    }

    private void showLogin() {
        stage.getScene().setRoot(new LoginView(users, this::showMain));
    }

    private void showMain(User user) {
        stage.getScene().setRoot(new MainView(user, users, inventory, sales, this::showLogin));
    }

    @Override
    public void stop() {
        if (db != null) {
            db.close();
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
