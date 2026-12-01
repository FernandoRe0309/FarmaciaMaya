package com.farmaciamaya.ui;

import com.farmaciamaya.model.Lot;
import com.farmaciamaya.model.Product;
import com.farmaciamaya.service.AppException;
import com.farmaciamaya.service.InventoryService;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;

/** Entrada de mercancía: registra un lote con su caducidad. */
final class LotDialog extends Dialog<Lot> {

    private Lot saved;

    LotDialog(Product product, InventoryService inventory) {
        setTitle("Recibir lote");
        setHeaderText(product.displayName());

        TextField lotNumber = new TextField();
        lotNumber.setPromptText("Viene impreso en la caja");
        DatePicker expiry = new DatePicker();
        expiry.setPromptText("dd/mm/aaaa");
        Spinner<Integer> quantity = new Spinner<>(1, 100_000, 1);
        quantity.setEditable(true);
        Label error = new Label();
        error.getStyleClass().add("error");
        error.setWrapText(true);

        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(10);
        grid.addRow(0, new Label("Número de lote"), lotNumber);
        grid.addRow(1, new Label("Caducidad"), expiry);
        grid.addRow(2, new Label("Cantidad (piezas)"), quantity);
        grid.add(error, 0, 3, 2, 1);

        getDialogPane().setContent(grid);
        getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        Button ok = (Button) getDialogPane().lookupButton(ButtonType.OK);
        ok.setText("Registrar");
        ok.addEventFilter(ActionEvent.ACTION, event -> {
            try {
                quantity.commitValue();
                // Acepta la fecha aunque se haya escrito a mano sin pulsar Enter
                expiry.setValue(expiry.getConverter().fromString(expiry.getEditor().getText()));
                saved = inventory.receiveLot(product.id(), lotNumber.getText(), expiry.getValue(), quantity.getValue());
            } catch (AppException e) {
                error.setText(e.getMessage());
                event.consume();
            } catch (RuntimeException e) {
                error.setText("Revisa la fecha de caducidad y la cantidad.");
                event.consume();
            }
        });
        setResultConverter(button -> button == ButtonType.OK ? saved : null);
        Platform.runLater(lotNumber::requestFocus);
    }
}
