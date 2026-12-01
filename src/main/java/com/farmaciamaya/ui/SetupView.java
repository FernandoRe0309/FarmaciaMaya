package com.farmaciamaya.ui;

import com.farmaciamaya.model.Role;
import com.farmaciamaya.service.AppException;
import com.farmaciamaya.service.UserService;
import javafx.application.Platform;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/** Primer arranque: crea la cuenta del administrador. */
public final class SetupView extends StackPane {

    public SetupView(UserService users, Runnable onDone) {
        Label title = new Label("Bienvenido a Farmacia Maya");
        title.getStyleClass().add("title");
        Label subtitle = new Label("Crea la cuenta del administrador. Con ella podrás dar de alta productos y cajeros.");
        subtitle.getStyleClass().add("muted");
        subtitle.setWrapText(true);

        TextField fullName = new TextField();
        fullName.setPromptText("Nombre completo");
        TextField username = new TextField();
        username.setPromptText("Usuario (por ejemplo: admin)");
        PasswordField password = new PasswordField();
        password.setPromptText("Contraseña (mínimo " + UserService.MIN_PASSWORD_LENGTH + " caracteres)");
        PasswordField confirm = new PasswordField();
        confirm.setPromptText("Repite la contraseña");
        Label error = new Label();
        error.getStyleClass().add("error");
        error.setWrapText(true);

        Button create = new Button("Crear administrador");
        create.getStyleClass().add("primary");
        create.setDefaultButton(true);
        create.setMaxWidth(Double.MAX_VALUE);
        create.setOnAction(e -> {
            try {
                if (!password.getText().equals(confirm.getText())) {
                    throw new AppException("Las contraseñas no coinciden.");
                }
                users.createUser(username.getText(), fullName.getText(), password.getText(), Role.ADMIN);
                Dialogs.info("Cuenta creada", "Ya puedes iniciar sesión con el usuario " + username.getText().trim() + ".");
                onDone.run();
            } catch (AppException ex) {
                error.setText(ex.getMessage());
            }
        });

        VBox card = new VBox(12, title, subtitle, fullName, username, password, confirm, error, create);
        card.getStyleClass().add("card");
        card.setMaxWidth(420);
        card.setMaxHeight(Region.USE_PREF_SIZE);
        getChildren().add(card);
        Platform.runLater(fullName::requestFocus);
    }
}
