package com.farmaciamaya.ui;

import com.farmaciamaya.model.User;
import com.farmaciamaya.service.InventoryService;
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

/** Pantalla principal. El cajero solo ve el punto de venta; el administrador ve todo. */
public final class MainView extends BorderPane {

    public MainView(User user, UserService users, InventoryService inventory, SalesService sales,
                    Runnable onLogout) {
        Label brand = new Label("Farmacia Maya");
        brand.getStyleClass().add("brand");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Label who = new Label(user.fullName() + "  ·  " + user.role().label());
        who.getStyleClass().add("muted");
        Button logout = new Button("Cerrar sesión");
        logout.setOnAction(e -> onLogout.run());

        HBox top = new HBox(12, brand, spacer, who, logout);
        top.setAlignment(Pos.CENTER_LEFT);
        top.getStyleClass().add("topbar");

        TabPane tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        tabs.getTabs().add(new Tab("Punto de venta", new PosView(user, inventory, sales)));

        if (user.isAdmin()) {
            InventoryView inventoryView = new InventoryView(inventory);
            Tab inventoryTab = new Tab("Inventario", inventoryView);
            inventoryTab.setOnSelectionChanged(e -> {
                if (inventoryTab.isSelected()) {
                    inventoryView.refresh();
                }
            });
            tabs.getTabs().addAll(inventoryTab, new Tab("Usuarios", new UsersView(user, users)));
        }

        setTop(top);
        setCenter(tabs);
    }
}
