package com.farmaciamaya.ui;

import com.farmaciamaya.model.Lot;
import com.farmaciamaya.model.Money;
import com.farmaciamaya.model.ProductStock;
import com.farmaciamaya.model.User;
import com.farmaciamaya.service.InventoryService;
import com.farmaciamaya.service.PurchaseService;
import javafx.css.PseudoClass;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** Catálogo e inventario (solo administradores). */
public final class InventoryView extends BorderPane {

    /** Avisar cuando un lote caduca en menos de este número de días. */
    private static final int EXPIRY_WARNING_DAYS = 90;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final PseudoClass LOW_STOCK = PseudoClass.getPseudoClass("low-stock");
    private static final PseudoClass EXPIRING = PseudoClass.getPseudoClass("expiring");

    private final InventoryService inventory;
    private final PurchaseService purchases;
    private final User user;
    private final TextField filter = new TextField();
    private final TableView<ProductStock> table = new TableView<>();
    private final Label summary = new Label();

    public InventoryView(InventoryService inventory, PurchaseService purchases, User user) {
        this.inventory = inventory;
        this.purchases = purchases;
        this.user = user;
        getStyleClass().add("page");

        filter.setPromptText("Filtrar por nombre, sustancia activa o código");
        filter.setPrefColumnCount(30);
        filter.textProperty().addListener((obs, old, text) -> refresh());

        Button add = new Button("Nuevo producto");
        add.getStyleClass().add("primary");
        add.setOnAction(e -> editProduct(null));
        Button edit = new Button("Editar");
        edit.setOnAction(e -> editProduct(table.getSelectionModel().getSelectedItem()));
        Button receive = new Button("Entrada de mercancía");
        receive.setOnAction(e -> receiveLot());
        Button lots = new Button("Ver lotes");
        lots.setOnAction(e -> showLots());
        Button deactivate = new Button("Dar de baja");
        deactivate.setOnAction(e -> deactivate());
        for (Button b : List.of(edit, receive, lots, deactivate)) {
            b.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull());
        }

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox toolbar = new HBox(8, filter, spacer, add, edit, receive, lots, deactivate);
        toolbar.setAlignment(Pos.CENTER_LEFT);

        configureTable();
        summary.getStyleClass().add("muted");

        VBox content = new VBox(10, toolbar, table, summary);
        VBox.setVgrow(table, Priority.ALWAYS);
        setCenter(content);
        refresh();
    }

    private void configureTable() {
        table.setPlaceholder(new Label("No hay productos. Pulsa \"Nuevo producto\" para empezar."));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.getColumns().addAll(
                Columns.text("Código", 130, (ProductStock s) -> Columns.orEmpty(s.product().barcode())),
                Columns.text("Producto", 220, (ProductStock s) -> s.product().name()),
                Columns.text("Sustancia activa", 160, (ProductStock s) -> Columns.orEmpty(s.product().activeIngredient())),
                Columns.text("Presentación", 150, (ProductStock s) -> Columns.orEmpty(s.product().presentation())),
                Columns.number("Precio", 90, (ProductStock s) -> Money.format(s.product().priceCents())),
                Columns.number("IVA", 50, (ProductStock s) -> s.product().taxRate() + "%"),
                Columns.number("Existencia", 85, (ProductStock s) -> String.valueOf(s.stock())),
                Columns.number("Mínimo", 70, (ProductStock s) -> String.valueOf(s.product().minStock())),
                Columns.text("Próx. caducidad", 115, (ProductStock s) ->
                        s.nextExpiry() == null ? "" : s.nextExpiry().format(DATE)),
                Columns.text("Receta", 60, (ProductStock s) -> s.product().requiresPrescription() ? "℞ Sí" : ""),
                Columns.number("Caducados", 85, (ProductStock s) -> s.expiredQty() == 0 ? "" : String.valueOf(s.expiredQty())),
                Columns.number("Último costo", 95, (ProductStock s) ->
                        s.lastCostCents() == null ? "—" : Money.format(s.lastCostCents())),
                Columns.number("Margen", 70, (ProductStock s) -> PurchaseDialog.formatMargin(s.marginPercent())));

        table.setRowFactory(t -> new TableRow<>() {
            @Override
            protected void updateItem(ProductStock item, boolean empty) {
                super.updateItem(item, empty);
                LocalDate today = inventory.today();
                pseudoClassStateChanged(LOW_STOCK, !empty && item != null && item.isLowStock());
                pseudoClassStateChanged(EXPIRING, !empty && item != null
                        && (item.expiresWithin(today, EXPIRY_WARNING_DAYS) || item.expiredQty() > 0));
            }
        });
        table.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2 && table.getSelectionModel().getSelectedItem() != null) {
                editProduct(table.getSelectionModel().getSelectedItem());
            }
        });
    }

    public void refresh() {
        Dialogs.guard(() -> {
            ProductStock selected = table.getSelectionModel().getSelectedItem();
            List<ProductStock> products = inventory.listProducts(filter.getText());
            table.getItems().setAll(products);
            if (selected != null) {
                products.stream()
                        .filter(p -> p.product().id() == selected.product().id())
                        .findFirst()
                        .ifPresent(p -> table.getSelectionModel().select(p));
            }
            LocalDate today = inventory.today();
            long low = products.stream().filter(ProductStock::isLowStock).count();
            long expiring = products.stream().filter(p -> p.expiresWithin(today, EXPIRY_WARNING_DAYS)).count();
            long expired = products.stream().filter(p -> p.expiredQty() > 0).count();
            summary.setText(products.size() + " productos  ·  " + low + " con existencia baja  ·  "
                    + expiring + " caducan en menos de " + EXPIRY_WARNING_DAYS + " días  ·  "
                    + expired + " con lotes caducados por retirar");
        });
    }

    private void editProduct(ProductStock current) {
        new ProductDialog(current == null ? null : current.product(), inventory::saveProduct)
                .showAndWait()
                .ifPresent(p -> refresh());
    }

    private void receiveLot() {
        ProductStock selected = table.getSelectionModel().getSelectedItem();
        if (selected == null) {
            return;
        }
        new PurchaseDialog(purchases, inventory, user, selected.product())
                .showAndWait()
                .ifPresent(lot -> refresh());
    }

    private void showLots() {
        ProductStock selected = table.getSelectionModel().getSelectedItem();
        if (selected == null) {
            return;
        }
        Dialogs.guard(() -> {
            LocalDate today = inventory.today();
            TableView<Lot> lotsTable = new TableView<>();
            lotsTable.setPlaceholder(new Label("Este producto no tiene lotes con existencias."));
            lotsTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
            lotsTable.getColumns().addAll(
                    Columns.text("Lote", 140, Lot::lotNumber),
                    Columns.text("Caducidad", 110, (Lot l) -> l.expiryDate().format(DATE)),
                    Columns.number("Cantidad", 90, (Lot l) -> String.valueOf(l.quantity())),
                    Columns.text("Estado", 110, (Lot l) -> l.isExpired(today) ? "CADUCADO" : "Vigente"));
            lotsTable.getItems().setAll(inventory.lotsOf(selected.product().id()));
            lotsTable.setPrefSize(520, 300);

            Alert alert = new Alert(Alert.AlertType.INFORMATION, null, ButtonType.CLOSE);
            alert.setTitle("Lotes");
            alert.setHeaderText(selected.product().displayName());
            alert.getDialogPane().setContent(lotsTable);
            alert.showAndWait();
        });
    }

    private void deactivate() {
        ProductStock selected = table.getSelectionModel().getSelectedItem();
        if (selected == null) {
            return;
        }
        if (Dialogs.confirm("¿Dar de baja \"" + selected.product().displayName() + "\"?\n"
                + "Dejará de aparecer en el catálogo y en el punto de venta. Su historial de ventas se conserva.")) {
            Dialogs.guard(() -> {
                inventory.deactivateProduct(selected.product().id());
                refresh();
            });
        }
    }
}
