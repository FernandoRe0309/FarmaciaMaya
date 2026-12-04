package com.farmaciamaya.ui;

import com.farmaciamaya.model.Cart;
import com.farmaciamaya.model.Money;
import com.farmaciamaya.model.Payment;
import com.farmaciamaya.model.PaymentMethod;
import com.farmaciamaya.model.Product;
import com.farmaciamaya.model.Reports.CashCount;
import com.farmaciamaya.model.SaleReceipt;
import com.farmaciamaya.model.User;
import com.farmaciamaya.service.AppException;
import com.farmaciamaya.service.InventoryService;
import com.farmaciamaya.service.ReportService;
import com.farmaciamaya.service.SalesService;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Punto de venta. Atajos: F2 buscar, F5–F8 forma de pago (efectivo, tarjeta, transferencia, mixto),
 * F12 cobrar, +/- cambiar cantidad, Supr quitar producto.
 * Con un lector de código de barras basta escanear: el lector escribe el código y pulsa Enter.
 */
public final class PosView extends BorderPane {

    private final User cashier;
    private final InventoryService inventory;
    private final SalesService sales;
    private final ReportService reports;
    private final MainView.Services services;
    private final Cart cart = new Cart();

    private final TextField search = new TextField();
    private final ListView<Product> results = new ListView<>();
    private final TableView<Cart.Line> cartTable = new TableView<>();
    private final Label subtotal = new Label();
    private final Label tax = new Label();
    private final Label total = new Label();
    private final Label change = new Label();
    private final TextField paid = new TextField();
    private final TextField cardAmount = new TextField();
    private final TextField transferAmount = new TextField();
    private final TextField cardReference = new TextField();
    private final TextField transferReference = new TextField();
    private final GridPane paymentRows = new GridPane();
    private final Map<PayMode, ToggleButton> modeToggles = new EnumMap<>(PayMode.class);
    private PayMode payMode = PayMode.EFECTIVO;

    /** Formas de cobro en pantalla. "Mixto" combina tarjeta, transferencia y efectivo. */
    private enum PayMode {
        EFECTIVO("Efectivo", KeyCode.F5),
        TARJETA("Tarjeta", KeyCode.F6),
        TRANSFERENCIA("Transferencia", KeyCode.F7),
        MIXTO("Mixto", KeyCode.F8);

        final String label;
        final KeyCode key;

        PayMode(String label, KeyCode key) {
            this.label = label;
            this.key = key;
        }
    }

    public PosView(User cashier, MainView.Services services) {
        this.cashier = cashier;
        this.services = services;
        this.inventory = services.inventory();
        this.sales = services.sales();
        this.reports = services.reports();
        getStyleClass().add("page");

        setCenter(buildCenter());
        setBottom(buildTotals());
        updateTotals();

        addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            if (e.getCode() == KeyCode.F2) {
                search.requestFocus();
                search.selectAll();
                e.consume();
            } else if (e.getCode() == KeyCode.F12) {
                checkout();
                e.consume();
            } else {
                for (PayMode mode : PayMode.values()) {
                    if (e.getCode() == mode.key) {
                        modeToggles.get(mode).setSelected(true);
                        (mode == PayMode.EFECTIVO || mode == PayMode.MIXTO ? paid : mode == PayMode.TARJETA
                                ? cardReference : transferReference).requestFocus();
                        e.consume();
                    }
                }
            }
        });
        Platform.runLater(search::requestFocus);
    }

    private HBox buildCenter() {
        search.setPromptText("Escanea el código o escribe el nombre o la sustancia activa  (F2)");
        search.getStyleClass().add("search");
        search.textProperty().addListener((obs, old, text) -> updateResults(text));
        search.setOnAction(e -> onSearchEnter());
        search.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.DOWN && !results.getItems().isEmpty()) {
                results.requestFocus();
                results.getSelectionModel().selectFirst();
                e.consume();
            }
        });

        results.setPlaceholder(new Label("Escribe al menos 2 letras para buscar"));
        results.setCellFactory(list -> new ListCell<>() {
            @Override
            protected void updateItem(Product p, boolean empty) {
                super.updateItem(p, empty);
                setText(empty || p == null ? null
                        : p.displayName() + "   " + Money.format(p.priceCents())
                        + (p.requiresPrescription() ? "   ℞" : ""));
            }
        });
        results.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2) {
                addSelectedResult();
            }
        });
        results.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.ENTER) {
                addSelectedResult();
                e.consume();
            }
        });

        VBox left = new VBox(8, search, results);
        VBox.setVgrow(results, Priority.ALWAYS);
        left.setPrefWidth(460);
        left.setMinWidth(360);

        cartTable.setPlaceholder(new Label("Aún no hay productos en la venta"));
        cartTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        cartTable.getColumns().addAll(
                Columns.text("Producto", 280, (Cart.Line l) -> l.product().displayName()
                        + (l.product().requiresPrescription() ? "  ℞" : "")),
                Columns.number("Precio", 90, (Cart.Line l) -> Money.format(l.product().priceCents())),
                Columns.number("Cant.", 60, (Cart.Line l) -> String.valueOf(l.quantity())),
                Columns.number("Importe", 100, (Cart.Line l) -> Money.format(l.totalCents())));
        cartTable.setOnKeyPressed(e -> {
            switch (e.getCode()) {
                case ADD, PLUS -> changeQuantity(1);
                case SUBTRACT, MINUS -> changeQuantity(-1);
                case DELETE, BACK_SPACE -> removeSelected();
                default -> {
                    return;
                }
            }
            e.consume();
        });

        Button minus = new Button("−");
        minus.setOnAction(e -> changeQuantity(-1));
        Button plus = new Button("+");
        plus.setOnAction(e -> changeQuantity(1));
        Button remove = new Button("Quitar");
        remove.setOnAction(e -> removeSelected());
        HBox cartButtons = new HBox(8, minus, plus, remove);

        Label cartTitle = new Label("Venta actual");
        cartTitle.getStyleClass().add("section");
        VBox right = new VBox(8, cartTitle, cartTable, cartButtons);
        VBox.setVgrow(cartTable, Priority.ALWAYS);
        HBox.setHgrow(right, Priority.ALWAYS);

        return new HBox(16, left, right);
    }

    private HBox buildTotals() {
        total.getStyleClass().add("total");
        paid.setPromptText("Vacío = pago exacto");
        for (TextField field : List.of(paid, cardAmount, transferAmount, cardReference, transferReference)) {
            field.setPrefColumnCount(9);
            field.textProperty().addListener((obs, old, text) -> updateTotals());
            field.setOnAction(e -> checkout());
        }
        cardReference.setPromptText("Últimos 4 o autorización");
        transferReference.setPromptText("Folio (opcional)");
        cardAmount.setPromptText("$0.00");
        transferAmount.setPromptText("$0.00");

        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(4);
        grid.addRow(0, new Label("Subtotal"), subtotal);
        grid.addRow(1, new Label("IVA"), tax);
        grid.addRow(2, new Label("Total"), total);

        ToggleGroup modes = new ToggleGroup();
        HBox modeButtons = new HBox(4);
        for (PayMode mode : PayMode.values()) {
            ToggleButton button = new ToggleButton(mode.label + " (" + mode.key.getName() + ")");
            button.setToggleGroup(modes);
            button.setUserData(mode);
            button.getStyleClass().add("pay-mode");
            modeButtons.getChildren().add(button);
            modeToggles.put(mode, button);
        }
        modes.selectedToggleProperty().addListener((obs, old, selected) -> {
            if (selected == null) {
                old.setSelected(true); // siempre debe haber una forma de pago elegida
                return;
            }
            payMode = (PayMode) selected.getUserData();
            rebuildPaymentRows();
        });
        modeToggles.get(PayMode.EFECTIVO).setSelected(true);
        paymentRows.setHgap(12);
        paymentRows.setVgap(4);
        VBox payment = new VBox(6, modeButtons, paymentRows);

        Button cancel = new Button("Cancelar venta");
        cancel.setOnAction(e -> {
            if (!cart.isEmpty() && Dialogs.confirm("¿Cancelar la venta actual?")) {
                resetSale();
            }
        });
        Button charge = new Button("Cobrar  (F12)");
        charge.getStyleClass().add("primary");
        charge.setOnAction(e -> checkout());
        Button cashCount = new Button("Corte de caja");
        cashCount.setOnAction(e -> showCashCount());
        Button returnButton = new Button("Devolución");
        returnButton.setOnAction(e -> startReturn());

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox secondary = new HBox(8, returnButton, cashCount);
        HBox bar = new HBox(32, grid, payment, spacer, secondary, cancel, charge);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.getStyleClass().add("totals");
        return bar;
    }

    private void updateResults(String text) {
        String t = text == null ? "" : text.trim();
        if (t.length() < 2) {
            results.getItems().clear();
            return;
        }
        Dialogs.guard(() -> results.getItems().setAll(inventory.search(t, 50)));
    }

    private void onSearchEnter() {
        String text = search.getText().trim();
        if (text.isEmpty()) {
            return;
        }
        Dialogs.guard(() -> {
            Optional<Product> byBarcode = inventory.findByBarcode(text);
            if (byBarcode.isPresent()) {
                addToCart(byBarcode.get());
            } else if (results.getItems().size() == 1) {
                addToCart(results.getItems().getFirst());
            } else if (!results.getItems().isEmpty()) {
                results.requestFocus();
                results.getSelectionModel().selectFirst();
            } else {
                Dialogs.error("No se encontró ningún producto con \"" + text + "\".");
                search.selectAll();
            }
        });
    }

    private void addSelectedResult() {
        Product selected = results.getSelectionModel().getSelectedItem();
        if (selected != null) {
            Dialogs.guard(() -> addToCart(selected));
        }
    }

    private void addToCart(Product product) {
        int available = inventory.availableStock(product.id());
        if (cart.quantityOf(product.id()) + 1 > available) {
            throw new AppException("No hay existencia suficiente de " + product.displayName()
                    + ". Disponibles: " + available + ".");
        }
        cart.add(product, 1);
        refreshCart(product.id());
        search.clear();
        search.requestFocus();
    }

    private void changeQuantity(int delta) {
        Cart.Line line = cartTable.getSelectionModel().getSelectedItem();
        if (line == null) {
            return;
        }
        Dialogs.guard(() -> {
            int newQuantity = line.quantity() + delta;
            if (delta > 0) {
                int available = inventory.availableStock(line.product().id());
                if (newQuantity > available) {
                    throw new AppException("Solo hay " + available + " disponibles de " + line.product().displayName() + ".");
                }
            }
            cart.setQuantity(line.product().id(), newQuantity);
            refreshCart(line.product().id());
        });
    }

    private void removeSelected() {
        Cart.Line line = cartTable.getSelectionModel().getSelectedItem();
        if (line != null) {
            cart.remove(line.product().id());
            refreshCart(-1);
        }
    }

    private void refreshCart(long selectProductId) {
        cartTable.getItems().setAll(cart.lines());
        cartTable.getItems().stream()
                .filter(l -> l.product().id() == selectProductId)
                .findFirst()
                .ifPresent(l -> cartTable.getSelectionModel().select(l));
        updateTotals();
    }

    /** Muestra solo los campos de la forma de pago elegida. */
    private void rebuildPaymentRows() {
        paymentRows.getChildren().clear();
        int row = 0;
        switch (payMode) {
            case EFECTIVO -> paymentRows.addRow(row++, new Label("Pago con"), paid);
            case TARJETA -> paymentRows.addRow(row++, new Label("Referencia"), cardReference);
            case TRANSFERENCIA -> paymentRows.addRow(row++, new Label("Folio"), transferReference);
            case MIXTO -> {
                paymentRows.addRow(row++, new Label("Tarjeta"), cardAmount, cardReference);
                paymentRows.addRow(row++, new Label("Transferencia"), transferAmount, transferReference);
                paymentRows.addRow(row++, new Label("Efectivo: pago con"), paid);
            }
        }
        paymentRows.addRow(row, new Label("Cambio"), change);
        updateTotals();
    }

    private void updateTotals() {
        subtotal.setText(Money.format(cart.subtotalCents()));
        tax.setText(Money.format(cart.taxCents()));
        total.setText(Money.format(cart.totalCents()));
        if (payMode == PayMode.TARJETA || payMode == PayMode.TRANSFERENCIA) {
            change.setText("Sin cambio: se cobra el total exacto");
            return;
        }
        try {
            long electronic = payMode == PayMode.MIXTO ? amountOrZero(cardAmount) + amountOrZero(transferAmount) : 0;
            long cashDue = cart.totalCents() - electronic;
            if (cashDue < 0) {
                change.setText("Tarjeta + transferencia exceden el total");
                return;
            }
            if (paid.getText().isBlank()) {
                change.setText(payMode == PayMode.MIXTO && cart.totalCents() > 0
                        ? "Efectivo a cobrar: " + Money.format(cashDue) : "—");
                return;
            }
            long diff = Money.parse(paid.getText()) - cashDue;
            change.setText(diff >= 0 ? Money.format(diff) : "Faltan " + Money.format(-diff));
        } catch (IllegalArgumentException e) {
            change.setText("Importe no válido");
        }
    }

    private void checkout() {
        if (cart.isEmpty()) {
            return;
        }
        Dialogs.guard(() -> {
            long total = cart.totalCents();
            List<Payment> electronic = new ArrayList<>();
            long cash;
            switch (payMode) {
                case TARJETA -> {
                    electronic.add(new Payment(PaymentMethod.TARJETA, total, cardReference.getText()));
                    cash = 0;
                }
                case TRANSFERENCIA -> {
                    electronic.add(new Payment(PaymentMethod.TRANSFERENCIA, total, transferReference.getText()));
                    cash = 0;
                }
                case MIXTO -> {
                    long card = amountOrZero(cardAmount);
                    long transfer = amountOrZero(transferAmount);
                    electronic.add(new Payment(PaymentMethod.TARJETA, card, cardReference.getText()));
                    electronic.add(new Payment(PaymentMethod.TRANSFERENCIA, transfer, transferReference.getText()));
                    cash = paid.getText().isBlank() ? Math.max(0, total - card - transfer) : Money.parse(paid.getText());
                }
                default -> cash = paid.getText().isBlank() ? total : Money.parse(paid.getText());
            }
            if (cart.requiresPrescription() && !Dialogs.confirm(
                    "La venta incluye medicamentos que requieren receta médica (℞).\n¿Ya verificaste la receta?")) {
                return;
            }
            SaleReceipt receipt = sales.checkout(cart, electronic, cash, cashier);
            resetSale();
            showReceipt(receipt);
            search.requestFocus();
        });
    }

    private static long amountOrZero(TextField field) {
        return field.getText().isBlank() ? 0 : Money.parse(field.getText());
    }

    private void resetSale() {
        cart.clear();
        for (TextField field : List.of(paid, cardAmount, transferAmount, cardReference, transferReference)) {
            field.clear();
        }
        modeToggles.get(PayMode.EFECTIVO).setSelected(true);
        search.clear();
        refreshCart(-1);
    }

    private void showReceipt(SaleReceipt receipt) {
        String header = receipt.cashTenderedCents() > 0
                ? "Cambio: " + Money.format(receipt.changeCents())
                : "Cobrado: " + Money.format(receipt.totalCents());
        showPrintable("Venta registrada", header, receipt.toText());
    }

    private void showCashCount() {
        Dialogs.guard(() -> {
            CashCount count = reports.cashCount(cashier, reports.today());
            String header = count.summary().salesCount() == 0 && count.summary().returnsCount() == 0
                    ? "Hoy no has registrado ventas."
                    : count.summary().salesCount() + " ventas · Efectivo esperado: "
                    + Money.format(count.summary().netTotalCents());
            showPrintable("Corte de caja", header, count.toText());
        });
    }

    /** Devolución o cancelación. Si quien atiende es cajero, primero autoriza un administrador. */
    private void startReturn() {
        Optional<User> authorizer = cashier.isAdmin()
                ? Optional.of(cashier)
                : new AuthorizeDialog(services.users(), "Una devolución").showAndWait();
        authorizer.flatMap(admin -> new ReturnDialog(services.returns(), cashier, admin).showAndWait())
                .ifPresent(receipt -> showPrintable("Devolución registrada",
                        "Reembolsar " + Money.format(receipt.totalCents()) + " en "
                                + receipt.refundMethod().label().toLowerCase(), receipt.toText()));
        search.requestFocus();
    }

    /** Muestra un texto de ticket o corte con la opción de imprimirlo. */
    private void showPrintable(String title, String header, String text) {
        ButtonType print = new ButtonType("Imprimir", ButtonBar.ButtonData.LEFT);
        Alert alert = new Alert(Alert.AlertType.INFORMATION, null, print, ButtonType.OK);
        alert.setTitle(title);
        alert.setHeaderText(header);
        alert.getDialogPane().setContent(Printing.preview(text));
        // Imprimir sin cerrar el diálogo, por si se necesita una segunda copia
        alert.getDialogPane().lookupButton(print).addEventFilter(ActionEvent.ACTION, e -> {
            Printing.print(text, getScene().getWindow());
            e.consume();
        });
        alert.showAndWait();
    }
}
