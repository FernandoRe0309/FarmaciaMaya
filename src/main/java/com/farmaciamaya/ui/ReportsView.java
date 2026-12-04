package com.farmaciamaya.ui;

import com.farmaciamaya.model.Money;
import com.farmaciamaya.model.Purchases.Profit;
import com.farmaciamaya.model.Reports.CashierSales;
import com.farmaciamaya.model.Reports.DaySales;
import com.farmaciamaya.model.Reports.MethodTotal;
import com.farmaciamaya.model.Reports.ProductSales;
import com.farmaciamaya.model.Reports.Summary;
import com.farmaciamaya.service.PurchaseService;
import com.farmaciamaya.service.ReportService;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Reportes de ventas (solo administradores). */
public final class ReportsView extends BorderPane {

    private static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("EEE dd/MM/yyyy", Locale.forLanguageTag("es-MX"));
    private static final int TOP_PRODUCTS = 20;

    private final ReportService reports;
    private final PurchaseService purchases;
    private final DatePicker from = new DatePicker();
    private final DatePicker to = new DatePicker();
    private final Label salesCount = kpiValue();
    private final Label total = kpiValue();
    private final Label tax = kpiValue();
    private final Label average = kpiValue();
    private final Label refunds = kpiValue();
    private final Label net = kpiValue();
    private final Label profit = kpiValue();
    private final Label profitNote = new Label();
    private final TableView<DaySales> days = new TableView<>();
    private final TableView<ProductSales> products = new TableView<>();
    private final TableView<CashierSales> cashiers = new TableView<>();
    private final TableView<MethodTotal> methods = new TableView<>();

    public ReportsView(ReportService reports, PurchaseService purchases) {
        this.reports = reports;
        this.purchases = purchases;
        getStyleClass().add("page");

        LocalDate today = reports.today();
        from.setValue(today);
        to.setValue(today);
        from.valueProperty().addListener((o, a, b) -> refresh());
        to.valueProperty().addListener((o, a, b) -> refresh());

        Button todayButton = new Button("Hoy");
        todayButton.setOnAction(e -> setRange(reports.today(), reports.today()));
        Button weekButton = new Button("Últimos 7 días");
        weekButton.setOnAction(e -> setRange(reports.today().minusDays(6), reports.today()));
        Button monthButton = new Button("Este mes");
        monthButton.setOnAction(e -> setRange(reports.today().withDayOfMonth(1), reports.today()));

        HBox toolbar = new HBox(8, new Label("Desde"), from, new Label("Hasta"), to, todayButton, weekButton, monthButton);
        toolbar.setAlignment(Pos.CENTER_LEFT);

        GridPane kpis = new GridPane();
        kpis.setHgap(40);
        kpis.addRow(0, kpiLabel("Ventas"), kpiLabel("Total vendido"), kpiLabel("Devoluciones"),
                kpiLabel("Venta neta"), kpiLabel("IVA neto"), kpiLabel("Ticket promedio"), kpiLabel("Utilidad bruta"));
        kpis.addRow(1, salesCount, total, refunds, net, tax, average, profit);
        profitNote.getStyleClass().add("muted");
        profitNote.setWrapText(true);
        kpis.add(profitNote, 0, 2, 7, 1);
        kpis.getStyleClass().add("kpis");

        days.setPlaceholder(new Label("Sin ventas en el periodo"));
        days.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        days.getColumns().addAll(
                Columns.text("Día", 150, (DaySales d) -> d.day().format(DATE)),
                Columns.number("Ventas", 70, (DaySales d) -> String.valueOf(d.salesCount())),
                Columns.number("Total", 110, (DaySales d) -> Money.format(d.totalCents())));

        products.setPlaceholder(new Label("Sin ventas en el periodo"));
        products.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        products.getColumns().addAll(
                Columns.text("Producto", 260, ProductSales::product),
                Columns.number("Piezas", 70, (ProductSales p) -> String.valueOf(p.quantity())),
                Columns.number("Importe", 110, (ProductSales p) -> Money.format(p.totalCents())));

        cashiers.setPlaceholder(new Label("Sin ventas en el periodo"));
        cashiers.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        cashiers.getColumns().addAll(
                Columns.text("Cajero", 180, CashierSales::cashier),
                Columns.number("Ventas", 70, (CashierSales c) -> String.valueOf(c.salesCount())),
                Columns.number("Total", 110, (CashierSales c) -> Money.format(c.totalCents())));

        methods.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        methods.setFixedCellSize(30);
        methods.setPrefHeight(30 * 4 + 32);
        methods.setMinHeight(30 * 4 + 32);
        methods.getColumns().addAll(
                Columns.text("Forma de pago", 120, (MethodTotal m) -> m.method().label()),
                Columns.number("Cobrado", 100, (MethodTotal m) -> Money.format(m.collectedCents())),
                Columns.number("Reembolsado", 100, (MethodTotal m) ->
                        m.refundedCents() == 0 ? "" : "-" + Money.format(m.refundedCents())),
                Columns.number("Neto", 100, (MethodTotal m) -> Money.format(m.netCents())));

        VBox left = titled("Ventas por día", days);
        VBox middle = titled("Productos más vendidos (top " + TOP_PRODUCTS + ", sin devoluciones)", products);
        VBox right = titled("Por cajero", cashiers);
        Label methodsTitle = new Label("Por forma de pago");
        methodsTitle.getStyleClass().add("section");
        right.getChildren().addAll(methodsTitle, methods);
        HBox.setHgrow(left, Priority.ALWAYS);
        HBox.setHgrow(middle, Priority.ALWAYS);
        HBox.setHgrow(right, Priority.ALWAYS);
        HBox tables = new HBox(16, left, middle, right);
        VBox.setVgrow(tables, Priority.ALWAYS);

        setCenter(new VBox(16, toolbar, kpis, tables));
        refresh();
    }

    public void refresh() {
        LocalDate start = from.getValue();
        LocalDate end = to.getValue();
        if (start == null || end == null) {
            return;
        }
        Dialogs.guard(() -> {
            Summary summary = reports.summary(start, end);
            salesCount.setText(String.valueOf(summary.salesCount()));
            total.setText(Money.format(summary.totalCents()));
            refunds.setText(summary.returnsCount() == 0 ? "—"
                    : "-" + Money.format(summary.refundCents()) + " (" + summary.returnsCount() + ")");
            net.setText(Money.format(summary.netTotalCents()));
            tax.setText(Money.format(summary.netTaxCents()));
            average.setText(Money.format(summary.averageTicketCents()));
            days.getItems().setAll(reports.byDay(start, end));
            products.getItems().setAll(reports.topProducts(start, end, TOP_PRODUCTS));
            cashiers.getItems().setAll(reports.byCashier(start, end));
            methods.getItems().setAll(reports.byPaymentMethod(start, end, null));
            Profit p = purchases.profit(start, end);
            Double margin = p.marginPercent();
            profit.setText(margin == null ? "—" : Money.format(p.profitCents()) + " (" + PurchaseDialog.formatMargin(margin) + ")");
            profitNote.setText("Utilidad = venta sin IVA − costo sin IVA del lote de cada pieza, sin devoluciones."
                    + (p.piecesWithoutCost() == 0 ? "" : "  ⚠ " + p.piecesWithoutCost()
                    + " piezas vendidas son de lotes sin costo registrado y no se incluyen."));
        });
    }

    private void setRange(LocalDate start, LocalDate end) {
        // Cambia "desde" primero si el nuevo rango empieza después del actual "hasta", y al revés
        if (to.getValue() != null && start.isAfter(to.getValue())) {
            to.setValue(end);
            from.setValue(start);
        } else {
            from.setValue(start);
            to.setValue(end);
        }
    }

    private static VBox titled(String title, TableView<?> table) {
        Label label = new Label(title);
        label.getStyleClass().add("section");
        VBox box = new VBox(8, label, table);
        VBox.setVgrow(table, Priority.ALWAYS);
        return box;
    }

    private static Label kpiLabel(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("muted");
        return label;
    }

    private static Label kpiValue() {
        Label label = new Label();
        label.getStyleClass().add("kpi");
        return label;
    }
}
