package com.farmaciamaya.ui;

import com.farmaciamaya.model.Money;
import com.farmaciamaya.model.PaymentMethod;
import com.farmaciamaya.model.Returns.ReturnReceipt;
import com.farmaciamaya.model.Returns.SaleDetail;
import com.farmaciamaya.model.Returns.SaleLine;
import com.farmaciamaya.model.Returns.SaleRow;
import com.farmaciamaya.model.User;
import com.farmaciamaya.service.AppException;
import com.farmaciamaya.service.ReturnService;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory.IntegerSpinnerValueFactory;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

/** Devolución parcial o total de una venta. Se abre ya autorizada por un administrador. */
final class ReturnDialog extends Dialog<ReturnReceipt> {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private final ReturnService returns;
    private final TextField ticket = new TextField();
    private final TableView<SaleRow> todaySales = new TableView<>();
    private final Label saleHeader = new Label("Busca el ticket o elígelo de la lista de ventas de hoy.");
    private final GridPane linesGrid = new GridPane();
    private final Map<Long, Spinner<Integer>> spinners = new LinkedHashMap<>();
    private final Label totalLabel = new Label();
    private final TextField reason = new TextField();
    private final RadioButton restock = new RadioButton("Están en buen estado: regresarlos al inventario");
    private final RadioButton discard = new RadioButton("No se pueden revender: darlos de baja (merma)");
    private final ChoiceBox<PaymentMethod> refundMethod = new ChoiceBox<>();
    private final Label paidWith = new Label();
    private final Label error = new Label();
    private SaleDetail sale;
    private ReturnReceipt saved;

    ReturnDialog(ReturnService returns, User cashier, User authorizer) {
        this.returns = returns;
        setTitle("Devolución");
        setHeaderText("Devolución o cancelación de venta  ·  Autoriza: " + authorizer.fullName());
        setResizable(true);

        ticket.setPromptText("Número de ticket");
        ticket.setPrefColumnCount(10);
        ticket.setOnAction(e -> loadTicket());
        Button search = new Button("Buscar");
        search.setOnAction(e -> loadTicket());
        HBox searchBar = new HBox(8, new Label("Ticket #"), ticket, search);
        searchBar.setAlignment(Pos.CENTER_LEFT);

        todaySales.setPlaceholder(new Label("Hoy no hay ventas"));
        todaySales.setPrefHeight(150);
        todaySales.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        todaySales.getColumns().addAll(
                Columns.number("Ticket", 70, (SaleRow r) -> "#" + r.saleId()),
                Columns.text("Hora", 70, (SaleRow r) -> r.createdAt().format(TIME)),
                Columns.text("Cajero", 160, SaleRow::cashierName),
                Columns.number("Total", 100, (SaleRow r) -> Money.format(r.totalCents())),
                Columns.number("Devuelto", 100, (SaleRow r) -> r.returnedCents() == 0 ? "" : Money.format(r.returnedCents())));
        todaySales.getSelectionModel().selectedItemProperty().addListener((o, old, row) -> {
            if (row != null) {
                ticket.setText(String.valueOf(row.saleId()));
                loadTicket();
            }
        });
        Dialogs.guard(() -> todaySales.getItems().setAll(returns.salesOf(returns.today())));

        saleHeader.getStyleClass().add("section");
        linesGrid.setHgap(14);
        linesGrid.setVgap(8);
        ScrollPane linesScroll = new ScrollPane(linesGrid);
        linesScroll.setFitToWidth(true);
        linesScroll.setPrefViewportHeight(180);

        Button all = new Button("Devolver todo");
        all.setOnAction(e -> spinners.values().forEach(s -> {
            IntegerSpinnerValueFactory factory = (IntegerSpinnerValueFactory) s.getValueFactory();
            factory.setValue(factory.getMax());
        }));
        totalLabel.getStyleClass().add("total");
        HBox totals = new HBox(16, all, new Label("Total a devolver:"), totalLabel);
        totals.setAlignment(Pos.CENTER_LEFT);

        reason.setPromptText("Por ejemplo: producto equivocado, cobro duplicado, cliente se arrepintió");
        ToggleGroup condition = new ToggleGroup();
        restock.setToggleGroup(condition);
        discard.setToggleGroup(condition);
        error.getStyleClass().add("error");
        error.setWrapText(true);

        refundMethod.getItems().addAll(PaymentMethod.values());
        refundMethod.setValue(PaymentMethod.EFECTIVO);
        paidWith.getStyleClass().add("muted");
        HBox refundRow = new HBox(10, new Label("Reembolsar en"), refundMethod, paidWith);
        refundRow.setAlignment(Pos.CENTER_LEFT);

        Label todayTitle = new Label("Ventas de hoy");
        todayTitle.getStyleClass().add("muted");
        VBox content = new VBox(10, searchBar, todayTitle, todaySales, saleHeader, linesScroll, totals, refundRow,
                new Label("Motivo"), reason, new Label("¿En qué estado están los productos?"), restock, discard, error);
        content.setPrefWidth(760);
        getDialogPane().setContent(content);
        getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        Button ok = (Button) getDialogPane().lookupButton(ButtonType.OK);
        ok.setText("Registrar devolución");
        ok.addEventFilter(ActionEvent.ACTION, event -> {
            try {
                saved = register(cashier, authorizer);
            } catch (AppException e) {
                error.setText(e.getMessage());
                event.consume();
            }
        });
        setResultConverter(button -> button == ButtonType.OK ? saved : null);
        updateTotal();
        Platform.runLater(ticket::requestFocus);
    }

    private void loadTicket() {
        error.setText("");
        long id;
        try {
            id = Long.parseLong(ticket.getText().trim().replace("#", ""));
        } catch (NumberFormatException e) {
            error.setText("Escribe el número de ticket.");
            return;
        }
        Dialogs.guard(() -> {
            sale = returns.findSale(id).orElse(null);
            showSale();
        });
    }

    private void showSale() {
        linesGrid.getChildren().clear();
        spinners.clear();
        if (sale == null) {
            saleHeader.setText("No existe ese ticket.");
            paidWith.setText("");
            updateTotal();
            return;
        }
        refundMethod.setValue(sale.suggestedRefundMethod());
        paidWith.setText("Se pagó con: " + sale.payments().stream()
                .map(p -> p.describe() + " " + Money.format(p.amountCents()))
                .reduce((a, b) -> a + " + " + b).orElse("—"));
        String returned = sale.returnedCents() == 0 ? ""
                : "  ·  Ya devuelto: " + Money.format(sale.returnedCents());
        saleHeader.setText("Ticket #" + sale.saleId() + "  ·  " + sale.createdAt().format(DATE_TIME) + "  ·  "
                + sale.cashierName() + "  ·  Total " + Money.format(sale.totalCents()) + returned);

        linesGrid.addRow(0, header("Producto"), header("Lote"), header("Vendidas"),
                header("Ya devueltas"), header("Precio"), header("A devolver"));
        int row = 1;
        for (SaleLine line : sale.lines()) {
            Spinner<Integer> qty = new Spinner<>(0, line.returnable(), 0);
            qty.setEditable(true);
            qty.setPrefWidth(90);
            qty.setDisable(line.returnable() == 0);
            qty.valueProperty().addListener((o, a, b) -> updateTotal());
            spinners.put(line.saleItemId(), qty);
            linesGrid.addRow(row++, new Label(line.product()), new Label(line.lotNumber()),
                    new Label(String.valueOf(line.quantity())), new Label(String.valueOf(line.returnedQuantity())),
                    new Label(Money.format(line.unitPriceCents())), qty);
        }
        if (sale.fullyReturned()) {
            error.setText("Esta venta ya se devolvió por completo.");
        }
        updateTotal();
    }

    private void updateTotal() {
        long total = 0;
        if (sale != null) {
            for (SaleLine line : sale.lines()) {
                Spinner<Integer> s = spinners.get(line.saleItemId());
                total += (long) s.getValue() * line.unitPriceCents();
            }
        }
        totalLabel.setText(Money.format(total));
    }

    private ReturnReceipt register(User cashier, User authorizer) {
        if (sale == null) {
            throw new AppException("Primero busca el ticket de la venta.");
        }
        if (!restock.isSelected() && !discard.isSelected()) {
            throw new AppException("Indica si los productos regresan al inventario o se dan de baja.");
        }
        Map<Long, Integer> quantities = new LinkedHashMap<>();
        spinners.forEach((id, spinner) -> {
            spinner.commitValue();
            quantities.put(id, spinner.getValue());
        });
        return returns.registerReturn(sale.saleId(), quantities, reason.getText(), restock.isSelected(),
                refundMethod.getValue(), cashier, authorizer);
    }

    private static Label header(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("muted");
        return label;
    }
}
