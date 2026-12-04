package com.farmaciamaya.service;

import com.farmaciamaya.db.Database;
import com.farmaciamaya.model.Cart;
import com.farmaciamaya.model.PaymentMethod;
import com.farmaciamaya.model.Product;
import com.farmaciamaya.model.Reports.MethodTotal;
import com.farmaciamaya.model.Role;
import com.farmaciamaya.model.User;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Una base de datos de la versión 0.1 debe actualizarse sola al abrirla con la versión nueva. */
class MigrationTest {

    @TempDir
    Path temp;

    @Test
    void upgradesAVersion1DatabaseKeepingItsData() throws Exception {
        Path file = temp.resolve("farmacia.db");
        try (Database db = Database.open(file)) {
            User admin = new UserService(db).createUser("admin", "Admin", "secreto123", Role.ADMIN);
            InventoryService inventory = new InventoryService(db);
            Product p = inventory.saveProduct(new Product(0, null, "Paracetamol", null, null, 2_500, 0, 0, false));
            inventory.receiveLot(p.id(), "L1", LocalDate.now().plusYears(1), 10);
            Cart cart = new Cart();
            cart.add(p, 2);
            new SalesService(db).checkout(cart, 5_000, admin);
        }
        // Deja la base de datos como la dejaba la versión 0.1
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + file);
             Statement s = c.createStatement()) {
            s.execute("DROP TABLE sale_payments");
            s.execute("DROP TABLE return_items");
            s.execute("DROP TABLE returns");
            s.execute("PRAGMA user_version = 1");
        }

        try (Database db = Database.open(file)) {
            assertTrue(new UserService(db).authenticate("admin", "secreto123").isPresent(), "los datos se conservan");
            assertEquals(3, scalar(db, "PRAGMA user_version"));
            assertEquals(3, scalar(db, "SELECT COUNT(*) FROM sqlite_master WHERE type = 'table'"
                    + " AND name IN ('returns', 'return_items', 'sale_payments')"));

            LocalDate today = LocalDate.now();
            MethodTotal cash = new ReportService(db).byPaymentMethod(today, today, null).stream()
                    .filter(m -> m.method() == PaymentMethod.EFECTIVO).findFirst().orElseThrow();
            assertEquals(5_000, cash.collectedCents(), "las ventas anteriores quedan como pagadas en efectivo");
        }
    }

    private static int scalar(Database db, String sql) {
        return db.query(c -> {
            try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery(sql)) {
                return rs.getInt(1);
            }
        });
    }
}
