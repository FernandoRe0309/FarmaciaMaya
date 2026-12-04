package com.farmaciamaya.ui;

import com.farmaciamaya.model.Money;
import com.farmaciamaya.model.Purchases.PurchaseDetail;
import com.farmaciamaya.model.Purchases.PurchaseLine;
import com.farmaciamaya.model.Purchases.PurchaseRow;
import com.farmaciamaya.model.User;
import com.farmaciamaya.service.InventoryService;
import com.farmaciamaya.service.PurchaseService;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** Entradas de mercancía y proveedores (solo administradores). */
public final class PurchasesView extends BorderPane {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final PurchaseService purchases;
    private final DatePicker from = new DatePicker();
    private final DatePicker to = new DatePicker();
    private final TableView<PurchaseRow> table = new TableView<>();
    private final Label summary = new Label();

    public PurchasesView(PurchaseService purchases, InventoryService inventory, User user) {
        this.purchases = purchases;
        getStyleClass().add("page");

        LocalDate today = purchases.today();
        from.setValue(today.withDayOfMonth(1));
        to.setValue(today);
        from.valueProperty().addListener((o, a, b) -> refresh());
        to.valueProperty().addListener((o, a, b) -> refresh());

        Button add = new Button("Nueva entrada");
        add.getStyleClass().add("primary");
        add.setOnAction(e -> new PurchaseDialog(purchases, inventory, user, null).showAndWait()
                .ifPresent(id -> refresh()));
        Button detail = new Button("Ver detalle");
        detail.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull());
        detail.setOnAction(e -> showDetail());
        Button suppliers = new Button("Proveedores");
        suppliers.setOnAction(e -> SupplierDialogs.manage(purchases));

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox toolbar = new HBox(8, new Label("Desde"), from, new Label("Hasta"), to, spacer, add, detail, suppliers);
        toolbar.setAlignment(Pos.CENTER_LEFT);

        table.setPlaceholder(new Label("No hay entradas en el periodo. Pulsa \"Nueva entrada\" al recibir mercancía."));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.getColumns().addAll(
                Columns.number("Entrada", 70, (PurchaseRow r) -> "#" + r.id()),
                Columns.text("Fecha", 130, (PurchaseRow r) -> r.receivedAt().format(DATE_TIME)),
                Columns.text("Proveedor", 200, PurchaseRow::supplierName),
                Columns.text("Factura", 120, (PurchaseRow r) -> Columns.orEmpty(r.invoiceNumber())),
                Columns.number("Productos", 80, (PurchaseRow r) -> String.valueOf(r.lineCount())),
                Columns.number("Piezas", 70, (PurchaseRow r) -> String.valueOf(r.pieces())),
                Columns.number("Total sin IVA", 110, (PurchaseRow r) -> Money.format(r.totalCostCents())),
                Columns.text("Recibió", 140, PurchaseRow::userName));
        table.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2) {
                showDetail();
            }
        });
        summary.getStyleClass().add("muted");

        VBox content = new VBox(10, toolbar, table, summary);
        VBox.setVgrow(table, Priority.ALWAYS);
        setCenter(content);
        refresh();
    }

    public void refresh() {
        if (from.getValue() == null || to.getValue() == null) {
            return;
        }
        Dialogs.guard(() -> {
            List<PurchaseRow> rows = purchases.listPurchases(from.getValue(), to.getValue());
            table.getItems().setAll(rows);
            summary.setText(rows.size() + " entradas  ·  " + rows.stream().mapToInt(PurchaseRow::pieces).sum()
                    + " piezas  ·  " + Money.format(rows.stream().mapToLong(PurchaseRow::totalCostCents).sum())
                    + " sin IVA");
        });
    }

    private void showDetail() {
        PurchaseRow selected = table.getSelectionModel().getSelectedItem();
        if (selected == null) {
            return;
        }
        Dialogs.guard(() -> purchases.purchaseDetail(selected.id()).ifPresent(this::showDetail));
    }

    private void showDetail(PurchaseDetail detail) {
        TableView<PurchaseLine> lines = new TableView<>();
        lines.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        lines.getColumns().addAll(
                Columns.text("Producto", 220, PurchaseLine::product),
                Columns.text("Lote", 90, PurchaseLine::lotNumber),
                Columns.text("Caducidad", 95, (PurchaseLine l) -> l.expiryDate().format(DATE)),
                Columns.number("Cant.", 60, (PurchaseLine l) -> String.valueOf(l.quantity())),
                Columns.number("Costo unit.", 90, (PurchaseLine l) -> Money.format(l.unitCostCents())),
                Columns.number("Importe", 100, (PurchaseLine l) -> Money.format(l.totalCents())));
        lines.getItems().setAll(detail.lines());
        lines.setPrefSize(720, 300);

        PurchaseRow h = detail.header();
        Alert alert = new Alert(Alert.AlertType.NONE, null, ButtonType.CLOSE);
        alert.setTitle("Entrada #" + h.id());
        alert.setHeaderText(h.supplierName() + (h.invoiceNumber() == null ? "" : "  ·  Factura " + h.invoiceNumber())
                + "  ·  " + h.receivedAt().format(DATE_TIME) + "  ·  Total " + Money.format(h.totalCostCents())
                + " sin IVA  ·  Recibió " + h.userName());
        alert.getDialogPane().setContent(lines);
        alert.showAndWait();
    }
}
