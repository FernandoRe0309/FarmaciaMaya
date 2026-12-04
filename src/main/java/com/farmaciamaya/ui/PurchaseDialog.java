package com.farmaciamaya.ui;

import com.farmaciamaya.model.Money;
import com.farmaciamaya.model.Product;
import com.farmaciamaya.model.Purchases;
import com.farmaciamaya.model.Purchases.LineInput;
import com.farmaciamaya.model.Purchases.Supplier;
import com.farmaciamaya.model.User;
import com.farmaciamaya.service.AppException;
import com.farmaciamaya.service.InventoryService;
import com.farmaciamaya.service.PurchaseService;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.ChoiceDialog;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;

/** Entrada de mercancía: una factura o remisión de un proveedor, con uno o varios lotes. */
final class PurchaseDialog extends Dialog<Long> {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final InventoryService inventory;
    private final ChoiceBox<Supplier> supplier = new ChoiceBox<>();
    private final TextField invoice = new TextField();
    private final TextField productSearch = new TextField();
    private final Label productLabel = new Label("Ningún producto elegido");
    private final TextField lotNumber = new TextField();
    private final DatePicker expiry = new DatePicker();
    private final Spinner<Integer> quantity = new Spinner<>(1, 100_000, 1);
    private final TextField unitCost = new TextField();
    private final TableView<LineInput> lines = new TableView<>();
    private final Label total = new Label();
    private final Label error = new Label();
    private Product product;
    private Long savedId;

    PurchaseDialog(PurchaseService purchases, InventoryService inventory, User user, Product preselected) {
        this.inventory = inventory;
        setTitle("Entrada de mercancía");
        setHeaderText("Registra la factura o remisión del proveedor con sus lotes y costos.");
        setResizable(true);

        Dialogs.guard(() -> supplier.getItems().setAll(purchases.listSuppliers(false)));
        Button newSupplier = new Button("Nuevo proveedor…");
        newSupplier.setOnAction(e -> SupplierDialogs.edit(purchases, null).ifPresent(s -> {
            supplier.getItems().add(s);
            supplier.setValue(s);
        }));
        invoice.setPromptText("Número de factura o remisión");
        HBox header = new HBox(8, new Label("Proveedor"), supplier, newSupplier, new Label("Factura"), invoice);
        header.setAlignment(Pos.CENTER_LEFT);

        productSearch.setPromptText("Código de barras o nombre, y Enter");
        productSearch.setPrefColumnCount(22);
        productSearch.setOnAction(e -> findProduct());
        productLabel.getStyleClass().add("section");
        lotNumber.setPromptText("Lote");
        lotNumber.setPrefColumnCount(10);
        expiry.setPromptText("Caducidad");
        expiry.setPrefWidth(140);
        quantity.setEditable(true);
        quantity.setPrefWidth(100);
        unitCost.setPromptText("Costo por pieza sin IVA");
        unitCost.setPrefColumnCount(10);
        unitCost.setOnAction(e -> addLine());
        Button add = new Button("Agregar renglón");
        add.setOnAction(e -> addLine());

        GridPane entry = new GridPane();
        entry.setHgap(8);
        entry.setVgap(6);
        entry.addRow(0, new Label("Producto"), productSearch, productLabel);
        GridPane.setColumnSpan(productLabel, 4);
        entry.addRow(1, new Label("Lote"), lotNumber, new Label("Caducidad"), expiry);
        entry.addRow(2, new Label("Cantidad"), quantity, new Label("Costo unitario"), unitCost, add);

        lines.setPlaceholder(new Label("Agrega los productos de la factura"));
        lines.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        lines.setPrefHeight(220);
        lines.getColumns().addAll(
                Columns.text("Producto", 220, (LineInput l) -> l.product().displayName()),
                Columns.text("Lote", 90, LineInput::lotNumber),
                Columns.text("Caducidad", 95, (LineInput l) -> l.expiryDate().format(DATE)),
                Columns.number("Cant.", 60, (LineInput l) -> String.valueOf(l.quantity())),
                Columns.number("Costo unit.", 90, (LineInput l) -> Money.format(l.unitCostCents())),
                Columns.number("Importe", 100, (LineInput l) -> Money.format(l.totalCents())),
                Columns.number("Margen", 70, (LineInput l) -> formatMargin(Purchases.margin(
                        l.product().priceCents(), l.product().taxRate(), l.unitCostCents()))));
        Button remove = new Button("Quitar renglón");
        remove.disableProperty().bind(lines.getSelectionModel().selectedItemProperty().isNull());
        remove.setOnAction(e -> {
            lines.getItems().remove(lines.getSelectionModel().getSelectedItem());
            updateTotal();
        });
        total.getStyleClass().add("total");
        HBox footer = new HBox(16, remove, new Label("Total sin IVA:"), total);
        footer.setAlignment(Pos.CENTER_LEFT);
        error.getStyleClass().add("error");
        error.setWrapText(true);

        Label hint = new Label("El margen compara el precio de venta actual (sin IVA) con el costo. "
                + "Si es bajo o negativo, revisa el precio en Inventario.");
        hint.getStyleClass().add("muted");
        hint.setWrapText(true);

        VBox content = new VBox(12, header, entry, lines, footer, hint, error);
        content.setPrefWidth(860);
        getDialogPane().setContent(content);
        getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        Button ok = (Button) getDialogPane().lookupButton(ButtonType.OK);
        ok.setText("Registrar entrada");
        ok.addEventFilter(ActionEvent.ACTION, event -> {
            try {
                if (supplier.getValue() == null) {
                    throw new AppException("Elige el proveedor.");
                }
                if (product != null && !lotNumber.getText().isBlank()) {
                    throw new AppException("Tienes un renglón sin agregar: pulsa \"Agregar renglón\" o bórralo.");
                }
                savedId = purchases.registerPurchase(supplier.getValue().id(), invoice.getText(),
                        List.copyOf(lines.getItems()), user);
            } catch (AppException e) {
                error.setText(e.getMessage());
                event.consume();
            }
        });
        setResultConverter(button -> button == ButtonType.OK ? savedId : null);

        if (preselected != null) {
            selectProduct(preselected);
        }
        updateTotal();
        Platform.runLater(() -> (supplier.getItems().isEmpty() ? newSupplier : productSearch).requestFocus());
    }

    private void findProduct() {
        String text = productSearch.getText().trim();
        if (text.isEmpty()) {
            return;
        }
        Dialogs.guard(() -> {
            Optional<Product> byBarcode = inventory.findByBarcode(text);
            if (byBarcode.isPresent()) {
                selectProduct(byBarcode.get());
                return;
            }
            List<Product> matches = inventory.search(text, 50);
            if (matches.isEmpty()) {
                error.setText("No se encontró \"" + text + "\". Si es nuevo, dalo de alta primero en Inventario.");
            } else if (matches.size() == 1) {
                selectProduct(matches.getFirst());
            } else {
                ChoiceDialog<Product> choose = new ChoiceDialog<>(matches.getFirst(), matches);
                choose.setTitle("Elegir producto");
                choose.setHeaderText("Hay varios productos que coinciden con \"" + text + "\"");
                choose.setContentText("Producto:");
                choose.showAndWait().ifPresent(this::selectProduct);
            }
        });
    }

    private void selectProduct(Product p) {
        product = p;
        error.setText("");
        productLabel.setText(p.displayName() + "  ·  precio " + Money.format(p.priceCents()));
        productSearch.clear();
        lotNumber.requestFocus();
    }

    private void addLine() {
        try {
            if (product == null) {
                throw new AppException("Primero busca el producto.");
            }
            if (lotNumber.getText().isBlank()) {
                throw new AppException("Escribe el número de lote.");
            }
            expiry.setValue(expiry.getConverter().fromString(expiry.getEditor().getText()));
            LocalDate date = expiry.getValue();
            if (date == null) {
                throw new AppException("Indica la caducidad.");
            }
            quantity.commitValue();
            long cost = Money.parse(unitCost.getText());
            lines.getItems().add(new LineInput(product, lotNumber.getText().trim(), date, quantity.getValue(), cost));
            product = null;
            productLabel.setText("Ningún producto elegido");
            lotNumber.clear();
            expiry.setValue(null);
            expiry.getEditor().clear();
            quantity.getValueFactory().setValue(1);
            unitCost.clear();
            error.setText("");
            updateTotal();
            productSearch.requestFocus();
        } catch (AppException e) {
            error.setText(e.getMessage());
        } catch (IllegalArgumentException e) {
            error.setText("Costo: " + e.getMessage());   // mensajes de Money.parse
        } catch (RuntimeException e) {
            error.setText("Revisa la caducidad (dd/mm/aaaa).");
        }
    }

    private void updateTotal() {
        total.setText(Money.format(lines.getItems().stream().mapToLong(LineInput::totalCents).sum()));
    }

    static String formatMargin(Double margin) {
        return margin == null ? "—" : String.format(java.util.Locale.forLanguageTag("es-MX"), "%.1f%%", margin);
    }
}
