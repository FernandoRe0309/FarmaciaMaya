package com.farmaciamaya.ui;

import com.farmaciamaya.model.Money;
import com.farmaciamaya.model.Product;
import com.farmaciamaya.service.AppException;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;

import java.util.function.UnaryOperator;

/** Alta y edición de productos. El diálogo solo se cierra cuando el producto se guardó bien. */
final class ProductDialog extends Dialog<Product> {

    private Product saved;

    ProductDialog(Product current, UnaryOperator<Product> saver) {
        setTitle(current == null ? "Nuevo producto" : "Editar producto");
        setHeaderText(current == null ? "Datos del nuevo producto" : current.displayName());

        TextField barcode = new TextField(current == null ? "" : Columns.orEmpty(current.barcode()));
        barcode.setPromptText("Escanéalo o escríbelo (opcional)");
        TextField name = new TextField(current == null ? "" : current.name());
        name.setPromptText("Por ejemplo: Paracetamol");
        TextField ingredient = new TextField(current == null ? "" : Columns.orEmpty(current.activeIngredient()));
        TextField presentation = new TextField(current == null ? "" : Columns.orEmpty(current.presentation()));
        presentation.setPromptText("Por ejemplo: 500 mg, 20 tabletas");
        TextField price = new TextField(current == null ? "" : Money.format(current.priceCents()));
        price.setPromptText("Precio al público con IVA");
        ChoiceBox<Integer> tax = new ChoiceBox<>();
        tax.getItems().addAll(0, 16);
        tax.setValue(current == null ? 0 : current.taxRate());
        tax.setConverter(new javafx.util.StringConverter<>() {
            @Override
            public String toString(Integer rate) {
                return rate == null ? "" : rate == 0 ? "0% (medicamentos)" : rate + "%";
            }

            @Override
            public Integer fromString(String s) {
                return null;
            }
        });
        Spinner<Integer> minStock = new Spinner<>(0, 100_000, current == null ? 5 : current.minStock());
        minStock.setEditable(true);
        CheckBox prescription = new CheckBox("Requiere receta médica");
        prescription.setSelected(current != null && current.requiresPrescription());
        Label error = new Label();
        error.getStyleClass().add("error");
        error.setWrapText(true);

        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(10);
        int row = 0;
        grid.addRow(row++, new Label("Código de barras"), barcode);
        grid.addRow(row++, new Label("Nombre *"), name);
        grid.addRow(row++, new Label("Sustancia activa"), ingredient);
        grid.addRow(row++, new Label("Presentación"), presentation);
        grid.addRow(row++, new Label("Precio *"), price);
        grid.addRow(row++, new Label("IVA"), tax);
        grid.addRow(row++, new Label("Existencia mínima"), minStock);
        grid.add(prescription, 1, row++);
        grid.add(error, 0, row, 2, 1);
        for (TextField field : new TextField[]{barcode, name, ingredient, presentation, price}) {
            field.setPrefColumnCount(26);
        }

        getDialogPane().setContent(grid);
        getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        Button ok = (Button) getDialogPane().lookupButton(ButtonType.OK);
        ok.setText("Guardar");
        ok.addEventFilter(ActionEvent.ACTION, event -> {
            try {
                minStock.commitValue();
                Product product = new Product(
                        current == null ? 0 : current.id(),
                        barcode.getText(),
                        name.getText(),
                        ingredient.getText(),
                        presentation.getText(),
                        Money.parse(price.getText()),
                        tax.getValue(),
                        minStock.getValue(),
                        prescription.isSelected());
                saved = saver.apply(product);
            } catch (AppException | IllegalArgumentException e) {
                error.setText(e.getMessage());
                event.consume();
            }
        });
        setResultConverter(button -> button == ButtonType.OK ? saved : null);
        Platform.runLater(current == null ? barcode::requestFocus : name::requestFocus);
    }
}
