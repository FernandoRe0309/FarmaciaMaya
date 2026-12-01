package com.farmaciamaya.ui;

import com.farmaciamaya.model.Cart;
import com.farmaciamaya.model.Money;
import com.farmaciamaya.model.Product;
import com.farmaciamaya.model.SaleReceipt;
import com.farmaciamaya.model.User;
import com.farmaciamaya.service.AppException;
import com.farmaciamaya.service.InventoryService;
import com.farmaciamaya.service.SalesService;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.util.Optional;

/**
 * Punto de venta. Atajos: F2 buscar, F12 cobrar, +/- cambiar cantidad, Supr quitar producto.
 * Con un lector de código de barras basta escanear: el lector escribe el código y pulsa Enter.
 */
public final class PosView extends BorderPane {

    private final User cashier;
    private final InventoryService inventory;
    private final SalesService sales;
    private final Cart cart = new Cart();

    private final TextField search = new TextField();
    private final ListView<Product> results = new ListView<>();
    private final TableView<Cart.Line> cartTable = new TableView<>();
    private final Label subtotal = new Label();
    private final Label tax = new Label();
    private final Label total = new Label();
    private final Label change = new Label();
    private final TextField paid = new TextField();

    public PosView(User cashier, InventoryService inventory, SalesService sales) {
        this.cashier = cashier;
        this.inventory = inventory;
        this.sales = sales;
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
        paid.setPrefColumnCount(10);
        paid.textProperty().addListener((obs, old, text) -> updateTotals());
        paid.setOnAction(e -> checkout());

        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(4);
        grid.addRow(0, new Label("Subtotal"), subtotal);
        grid.addRow(1, new Label("IVA"), tax);
        grid.addRow(2, new Label("Total"), total);

        GridPane payment = new GridPane();
        payment.setHgap(12);
        payment.setVgap(4);
        payment.addRow(0, new Label("Pago con"), paid);
        payment.addRow(1, new Label("Cambio"), change);

        Button cancel = new Button("Cancelar venta");
        cancel.setOnAction(e -> {
            if (!cart.isEmpty() && Dialogs.confirm("¿Cancelar la venta actual?")) {
                resetSale();
            }
        });
        Button charge = new Button("Cobrar  (F12)");
        charge.getStyleClass().add("primary");
        charge.setOnAction(e -> checkout());

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox bar = new HBox(32, grid, payment, spacer, cancel, charge);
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

    private void updateTotals() {
        subtotal.setText(Money.format(cart.subtotalCents()));
        tax.setText(Money.format(cart.taxCents()));
        total.setText(Money.format(cart.totalCents()));
        String text = paid.getText();
        if (text == null || text.isBlank()) {
            change.setText("—");
            return;
        }
        try {
            long diff = Money.parse(text) - cart.totalCents();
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
            long paidCents = paid.getText().isBlank() ? cart.totalCents() : Money.parse(paid.getText());
            if (cart.requiresPrescription() && !Dialogs.confirm(
                    "La venta incluye medicamentos que requieren receta médica (℞).\n¿Ya verificaste la receta?")) {
                return;
            }
            SaleReceipt receipt = sales.checkout(cart, paidCents, cashier);
            resetSale();
            showReceipt(receipt);
            search.requestFocus();
        });
    }

    private void resetSale() {
        cart.clear();
        paid.clear();
        search.clear();
        refreshCart(-1);
    }

    private static void showReceipt(SaleReceipt receipt) {
        TextArea text = new TextArea(receipt.toText());
        text.setEditable(false);
        text.setStyle("-fx-font-family: 'monospace'; -fx-font-size: 13px;");
        text.setPrefColumnCount(42);
        text.setPrefRowCount(Math.min(30, receipt.toText().split("\n").length + 1));

        Alert alert = new Alert(Alert.AlertType.INFORMATION, null, ButtonType.OK);
        alert.setTitle("Venta registrada");
        alert.setHeaderText("Cambio: " + Money.format(receipt.changeCents()));
        alert.getDialogPane().setContent(text);
        alert.showAndWait();
    }
}
