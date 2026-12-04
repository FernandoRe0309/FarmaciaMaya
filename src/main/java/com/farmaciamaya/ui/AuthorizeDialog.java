package com.farmaciamaya.ui;

import com.farmaciamaya.model.User;
import com.farmaciamaya.service.AppException;
import com.farmaciamaya.service.UserService;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;

/** Pide usuario y contraseña de un administrador para autorizar una operación del cajero. */
final class AuthorizeDialog extends Dialog<User> {

    private User authorized;

    AuthorizeDialog(UserService users, String operation) {
        setTitle("Autorización");
        setHeaderText(operation + " requiere autorización de un administrador.");

        TextField username = new TextField();
        username.setPromptText("Usuario del administrador");
        PasswordField password = new PasswordField();
        Label error = new Label();
        error.getStyleClass().add("error");

        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(10);
        grid.addRow(0, new Label("Usuario"), username);
        grid.addRow(1, new Label("Contraseña"), password);
        grid.add(error, 0, 2, 2, 1);

        getDialogPane().setContent(grid);
        getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        Button ok = (Button) getDialogPane().lookupButton(ButtonType.OK);
        ok.setText("Autorizar");
        ok.addEventFilter(ActionEvent.ACTION, event -> {
            try {
                authorized = users.authorizeAdmin(username.getText(), password.getText());
            } catch (AppException e) {
                error.setText(e.getMessage());
                password.clear();
                event.consume();
            }
        });
        setResultConverter(button -> button == ButtonType.OK ? authorized : null);
        Platform.runLater(username::requestFocus);
    }
}
