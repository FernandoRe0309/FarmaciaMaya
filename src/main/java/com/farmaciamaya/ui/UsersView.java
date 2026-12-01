package com.farmaciamaya.ui;

import com.farmaciamaya.model.Role;
import com.farmaciamaya.model.User;
import com.farmaciamaya.service.AppException;
import com.farmaciamaya.service.UserService;
import javafx.event.ActionEvent;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

/** Administración de cuentas (solo administradores). */
public final class UsersView extends BorderPane {

    private final User actor;
    private final UserService users;
    private final TableView<User> table = new TableView<>();

    public UsersView(User actor, UserService users) {
        this.actor = actor;
        this.users = users;
        getStyleClass().add("page");

        Button add = new Button("Nuevo usuario");
        add.getStyleClass().add("primary");
        add.setOnAction(e -> createUser());
        Button reset = new Button("Cambiar contraseña");
        reset.setOnAction(e -> resetPassword());
        Button toggle = new Button("Activar / desactivar");
        toggle.setOnAction(e -> toggleActive());
        reset.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull());
        toggle.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull());

        HBox toolbar = new HBox(8, add, reset, toggle);
        toolbar.setAlignment(Pos.CENTER_LEFT);

        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.getColumns().addAll(
                Columns.text("Nombre", 260, User::fullName),
                Columns.text("Usuario", 160, User::username),
                Columns.text("Rol", 140, (User u) -> u.role().label()),
                Columns.text("Estado", 120, (User u) -> u.active() ? "Activo" : "Desactivado"));

        VBox content = new VBox(10, toolbar, table);
        VBox.setVgrow(table, javafx.scene.layout.Priority.ALWAYS);
        setCenter(content);
        refresh();
    }

    private void refresh() {
        Dialogs.guard(() -> table.getItems().setAll(users.listUsers()));
    }

    private void createUser() {
        TextField fullName = new TextField();
        TextField username = new TextField();
        ChoiceBox<Role> role = new ChoiceBox<>();
        role.getItems().addAll(Role.values());
        role.setValue(Role.CAJERO);
        PasswordField password = new PasswordField();
        password.setPromptText("Mínimo " + UserService.MIN_PASSWORD_LENGTH + " caracteres");
        PasswordField confirm = new PasswordField();

        GridPane grid = form();
        grid.addRow(0, new Label("Nombre completo"), fullName);
        grid.addRow(1, new Label("Usuario"), username);
        grid.addRow(2, new Label("Rol"), role);
        grid.addRow(3, new Label("Contraseña"), password);
        grid.addRow(4, new Label("Repetir contraseña"), confirm);

        showForm("Nuevo usuario", null, grid, () -> {
            requireMatch(password, confirm);
            users.createUser(username.getText(), fullName.getText(), password.getText(), role.getValue());
        });
    }

    private void resetPassword() {
        User selected = table.getSelectionModel().getSelectedItem();
        if (selected == null) {
            return;
        }
        PasswordField password = new PasswordField();
        password.setPromptText("Mínimo " + UserService.MIN_PASSWORD_LENGTH + " caracteres");
        PasswordField confirm = new PasswordField();
        GridPane grid = form();
        grid.addRow(0, new Label("Nueva contraseña"), password);
        grid.addRow(1, new Label("Repetir contraseña"), confirm);

        showForm("Cambiar contraseña", selected.fullName() + " (" + selected.username() + ")", grid, () -> {
            requireMatch(password, confirm);
            users.resetPassword(selected.id(), password.getText());
        });
    }

    private void toggleActive() {
        User selected = table.getSelectionModel().getSelectedItem();
        if (selected == null) {
            return;
        }
        boolean activate = !selected.active();
        String verb = activate ? "activar" : "desactivar";
        if (Dialogs.confirm("¿Quieres " + verb + " la cuenta de " + selected.fullName() + "?")) {
            Dialogs.guard(() -> {
                users.setActive(selected.id(), activate, actor);
                refresh();
            });
        }
    }

    /** Muestra un formulario que solo se cierra si la acción termina sin errores. */
    private void showForm(String title, String header, GridPane grid, Runnable action) {
        Label error = new Label();
        error.getStyleClass().add("error");
        error.setWrapText(true);
        grid.add(error, 0, grid.getRowCount(), 2, 1);

        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle(title);
        dialog.setHeaderText(header == null ? title : header);
        dialog.getDialogPane().setContent(grid);
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        Button ok = (Button) dialog.getDialogPane().lookupButton(ButtonType.OK);
        ok.setText("Guardar");
        ok.addEventFilter(ActionEvent.ACTION, event -> {
            try {
                action.run();
            } catch (AppException e) {
                error.setText(e.getMessage());
                event.consume();
            }
        });
        dialog.showAndWait().filter(ButtonType.OK::equals).ifPresent(b -> refresh());
    }

    private static void requireMatch(PasswordField password, PasswordField confirm) {
        if (!password.getText().equals(confirm.getText())) {
            throw new AppException("Las contraseñas no coinciden.");
        }
    }

    private static GridPane form() {
        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(10);
        return grid;
    }
}
