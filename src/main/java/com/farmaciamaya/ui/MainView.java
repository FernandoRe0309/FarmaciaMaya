package com.farmaciamaya.ui;

import com.farmaciamaya.model.User;
import com.farmaciamaya.service.BackupService;
import com.farmaciamaya.service.InventoryService;
import com.farmaciamaya.service.PurchaseService;
import com.farmaciamaya.service.ReportService;
import com.farmaciamaya.service.ReturnService;
import com.farmaciamaya.service.SalesService;
import com.farmaciamaya.service.UserService;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;

import java.nio.file.Path;

/** Pantalla principal. El cajero solo ve el punto de venta; el administrador ve todo. */
public final class MainView extends BorderPane {

    /** Servicios que usa la interfaz, para no pasar cada uno por separado. */
    public record Services(UserService users, InventoryService inventory, SalesService sales,
                           ReturnService returns, PurchaseService purchases, ReportService reports,
                           BackupService backups) {
    }

    public MainView(User user, Services services, Runnable onLogout) {
        Label brand = new Label("Farmacia Maya");
        brand.getStyleClass().add("brand");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Label who = new Label(user.fullName() + "  ·  " + user.role().label());
        who.getStyleClass().add("muted");
        Button logout = new Button("Cerrar sesión");
        logout.setOnAction(e -> onLogout.run());

        HBox top = new HBox(12, brand, spacer, who);
        top.setAlignment(Pos.CENTER_LEFT);
        top.getStyleClass().add("topbar");

        TabPane tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        tabs.getTabs().add(new Tab("Punto de venta", new PosView(user, services)));

        if (user.isAdmin()) {
            InventoryView inventoryView = new InventoryView(services.inventory(), services.purchases(), user);
            PurchasesView purchasesView = new PurchasesView(services.purchases(), services.inventory(), user);
            ReportsView reportsView = new ReportsView(services.reports(), services.purchases());
            tabs.getTabs().addAll(
                    refreshOnSelect(new Tab("Inventario", inventoryView), inventoryView::refresh),
                    refreshOnSelect(new Tab("Compras", purchasesView), purchasesView::refresh),
                    refreshOnSelect(new Tab("Reportes", reportsView), reportsView::refresh),
                    new Tab("Usuarios", new UsersView(user, services.users())));

            Button backup = new Button("Respaldar ahora");
            backup.setOnAction(e -> Dialogs.guard(() -> {
                Path file = services.backups().backupNow();
                Dialogs.info("Respaldo creado", "Se guardó una copia de la base de datos en:\n" + file
                        + "\n\nCópiala también a una memoria USB o a la nube de vez en cuando.");
            }));
            top.getChildren().add(backup);
        }
        top.getChildren().add(logout);

        setTop(top);
        setCenter(tabs);
    }

    private static Tab refreshOnSelect(Tab tab, Runnable refresh) {
        tab.setOnSelectionChanged(e -> {
            if (tab.isSelected()) {
                refresh.run();
            }
        });
        return tab;
    }
}
