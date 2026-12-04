package com.farmaciamaya.ui;

import com.farmaciamaya.model.Purchases.Supplier;
import com.farmaciamaya.service.AppException;
import com.farmaciamaya.service.PurchaseService;
import javafx.event.ActionEvent;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.util.Optional;

/** Alta, edición y lista de proveedores. */
final class SupplierDialogs {

    private SupplierDialogs() {
    }

    /** Formulario de proveedor. Devuelve el proveedor guardado, o vacío si se canceló. */
    static Optional<Supplier> edit(PurchaseService purchases, Supplier current) {
        TextField name = new TextField(current == null ? "" : Columns.orEmpty(current.name()));
        TextField rfc = new TextField(current == null ? "" : Columns.orEmpty(current.rfc()));
        rfc.setPromptText("Opcional");
        TextField phone = new TextField(current == null ? "" : Columns.orEmpty(current.phone()));
        TextField email = new TextField(current == null ? "" : Columns.orEmpty(current.email()));
        TextField contact = new TextField(current == null ? "" : Columns.orEmpty(current.contact()));
        contact.setPromptText("Nombre del agente o vendedor");
        Label error = new Label();
        error.getStyleClass().add("error");
        error.setWrapText(true);

        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(10);
        grid.addRow(0, new Label("Nombre *"), name);
        grid.addRow(1, new Label("RFC"), rfc);
        grid.addRow(2, new Label("Teléfono"), phone);
        grid.addRow(3, new Label("Correo"), email);
        grid.addRow(4, new Label("Contacto"), contact);
        grid.add(error, 0, 5, 2, 1);
        for (TextField f : new TextField[]{name, rfc, phone, email, contact}) {
            f.setPrefColumnCount(26);
        }

        Supplier[] saved = new Supplier[1];
        Dialog<Supplier> dialog = new Dialog<>();
        dialog.setTitle(current == null ? "Nuevo proveedor" : "Editar proveedor");
        dialog.setHeaderText(current == null ? "Datos del proveedor" : current.name());
        dialog.getDialogPane().setContent(grid);
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        Button ok = (Button) dialog.getDialogPane().lookupButton(ButtonType.OK);
        ok.setText("Guardar");
        ok.addEventFilter(ActionEvent.ACTION, event -> {
            try {
                saved[0] = purchases.saveSupplier(new Supplier(current == null ? 0 : current.id(), name.getText(),
                        rfc.getText(), phone.getText(), email.getText(), contact.getText(),
                        current == null || current.active()));
            } catch (AppException e) {
                error.setText(e.getMessage());
                event.consume();
            }
        });
        dialog.setResultConverter(button -> button == ButtonType.OK ? saved[0] : null);
        javafx.application.Platform.runLater(name::requestFocus);
        return dialog.showAndWait();
    }

    /** Lista de proveedores con alta, edición y activación. */
    static void manage(PurchaseService purchases) {
        TableView<Supplier> table = new TableView<>();
        table.setPlaceholder(new Label("Aún no hay proveedores"));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.getColumns().addAll(
                Columns.text("Nombre", 200, Supplier::name),
                Columns.text("RFC", 120, (Supplier s) -> Columns.orEmpty(s.rfc())),
                Columns.text("Teléfono", 110, (Supplier s) -> Columns.orEmpty(s.phone())),
                Columns.text("Contacto", 150, (Supplier s) -> Columns.orEmpty(s.contact())),
                Columns.text("Estado", 90, (Supplier s) -> s.active() ? "Activo" : "Inactivo"));
        table.setPrefSize(760, 360);
        Runnable refresh = () -> Dialogs.guard(() -> table.getItems().setAll(purchases.listSuppliers(true)));
        refresh.run();

        Button add = new Button("Nuevo proveedor");
        add.getStyleClass().add("primary");
        add.setOnAction(e -> edit(purchases, null).ifPresent(s -> refresh.run()));
        Button editButton = new Button("Editar");
        editButton.setOnAction(e -> {
            Supplier selected = table.getSelectionModel().getSelectedItem();
            if (selected != null) {
                edit(purchases, selected).ifPresent(s -> refresh.run());
            }
        });
        Button toggle = new Button("Activar / desactivar");
        toggle.setOnAction(e -> {
            Supplier selected = table.getSelectionModel().getSelectedItem();
            if (selected != null) {
                Dialogs.guard(() -> {
                    purchases.setSupplierActive(selected.id(), !selected.active());
                    refresh.run();
                });
            }
        });
        editButton.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull());
        toggle.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull());
        HBox toolbar = new HBox(8, add, editButton, toggle);
        toolbar.setAlignment(Pos.CENTER_LEFT);

        Alert alert = new Alert(Alert.AlertType.NONE, null, ButtonType.CLOSE);
        alert.setTitle("Proveedores");
        alert.setHeaderText("Proveedores");
        alert.getDialogPane().setContent(new VBox(10, toolbar, table));
        alert.showAndWait();
    }
}
