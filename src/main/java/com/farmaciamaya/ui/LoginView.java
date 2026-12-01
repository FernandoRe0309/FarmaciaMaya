package com.farmaciamaya.ui;

import com.farmaciamaya.model.User;
import com.farmaciamaya.service.UserService;
import javafx.application.Platform;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.util.Optional;
import java.util.function.Consumer;

public final class LoginView extends StackPane {

    public LoginView(UserService users, Consumer<User> onLogin) {
        Label title = new Label("Farmacia Maya");
        title.getStyleClass().add("title");
        Label subtitle = new Label("Inicia sesión para continuar");
        subtitle.getStyleClass().add("muted");

        TextField username = new TextField();
        username.setPromptText("Usuario");
        PasswordField password = new PasswordField();
        password.setPromptText("Contraseña");
        Label error = new Label();
        error.getStyleClass().add("error");

        Button login = new Button("Entrar");
        login.getStyleClass().add("primary");
        login.setDefaultButton(true);
        login.setMaxWidth(Double.MAX_VALUE);
        login.setOnAction(e -> Dialogs.guard(() -> {
            Optional<User> user = users.authenticate(username.getText(), password.getText());
            if (user.isPresent()) {
                onLogin.accept(user.get());
            } else {
                error.setText("Usuario o contraseña incorrectos.");
                password.clear();
                password.requestFocus();
            }
        }));

        VBox card = new VBox(12, title, subtitle, username, password, error, login);
        card.getStyleClass().add("card");
        card.setMaxWidth(380);
        card.setMaxHeight(Region.USE_PREF_SIZE);
        getChildren().add(card);
        Platform.runLater(username::requestFocus);
    }
}
