package com.farmaciamaya.service;

import at.favre.lib.crypto.bcrypt.BCrypt;
import com.farmaciamaya.db.Database;
import com.farmaciamaya.model.PaymentMethod;
import com.farmaciamaya.model.ProductStock;
import com.farmaciamaya.model.Reports.MethodTotal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Una base de datos de la versión 0.1 (esquema 1) debe actualizarse sola al abrirla con la versión nueva. */
class MigrationTest {

    @TempDir
    Path temp;

    @Test
    void upgradesAVersion1DatabaseKeepingItsData() {
        Path file = temp.resolve("farmacia.db");
        String today = LocalDate.now().toString();
        String hash = BCrypt.withDefaults().hashToString(4, "secreto123".toCharArray());

        // Base de datos tal como la dejaba la versión 0.1, con una venta de 2 piezas en efectivo
        try (Database v1 = Database.open(file, 1)) {
            v1.query(c -> {
                try (Statement s = c.createStatement()) {
                    s.execute("INSERT INTO users (id, username, full_name, password_hash, role)"
                            + " VALUES (1, 'admin', 'Admin', '" + hash + "', 'ADMIN')");
                    s.execute("INSERT INTO products (id, name, price_cents) VALUES (1, 'Paracetamol', 2500)");
                    s.execute("INSERT INTO lots (id, product_id, lot_number, expiry_date, quantity)"
                            + " VALUES (1, 1, 'L1', '" + LocalDate.now().plusYears(1) + "', 8)");
                    s.execute("INSERT INTO sales (id, user_id, created_at, subtotal_cents, tax_cents, total_cents,"
                            + " paid_cents, change_cents) VALUES (1, 1, '" + today + "T10:00:00', 5000, 0, 5000, 5000, 0)");
                    s.execute("INSERT INTO sale_items (sale_id, product_id, lot_id, quantity, unit_price_cents,"
                            + " tax_rate, line_total_cents) VALUES (1, 1, 1, 2, 2500, 0, 5000)");
                }
                return null;
            });
        }

        try (Database db = Database.open(file)) {
            assertEquals(Database.latestSchemaVersion(), scalar(db, "PRAGMA user_version"));
            assertTrue(new UserService(db).authenticate("admin", "secreto123").isPresent(), "los usuarios se conservan");

            LocalDate day = LocalDate.now();
            MethodTotal cash = new ReportService(db).byPaymentMethod(day, day, null).stream()
                    .filter(m -> m.method() == PaymentMethod.EFECTIVO).findFirst().orElseThrow();
            assertEquals(5_000, cash.collectedCents(), "las ventas anteriores quedan como pagadas en efectivo");

            ProductStock stock = new InventoryService(db).listProducts("").getFirst();
            assertEquals(8, stock.stock(), "el inventario se conserva");
            assertNull(stock.lastCostCents(), "los lotes anteriores no tienen costo registrado");
            assertEquals(2, new PurchaseService(db).profit(day, day).piecesWithoutCost(),
                    "la utilidad avisa de las piezas vendidas sin costo");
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
