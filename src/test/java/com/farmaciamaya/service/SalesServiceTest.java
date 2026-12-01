package com.farmaciamaya.service;

import com.farmaciamaya.db.Database;
import com.farmaciamaya.model.Cart;
import com.farmaciamaya.model.Lot;
import com.farmaciamaya.model.Product;
import com.farmaciamaya.model.Role;
import com.farmaciamaya.model.SaleReceipt;
import com.farmaciamaya.model.User;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SalesServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 30);
    private static final Clock CLOCK = Clock.fixed(
            TODAY.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault());

    private Database db;
    private InventoryService inventory;
    private SalesService sales;
    private User cashier;
    private Product paracetamol;

    @BeforeEach
    void setUp() {
        db = Database.inMemory();
        inventory = new InventoryService(db, CLOCK);
        sales = new SalesService(db, CLOCK);
        cashier = new UserService(db).createUser("caja1", "Cajero Uno", "contraseña1", Role.CAJERO);
        paracetamol = inventory.saveProduct(new Product(0, "750100000001", "Paracetamol", "Paracetamol",
                "500 mg, 20 tabletas", 2_500, 0, 5, false));
    }

    @AfterEach
    void tearDown() {
        db.close();
    }

    @Test
    void sellsFromTheLotThatExpiresFirst() {
        Lot later = inventory.receiveLot(paracetamol.id(), "B-2", TODAY.plusMonths(12), 10);
        Lot sooner = inventory.receiveLot(paracetamol.id(), "A-1", TODAY.plusMonths(2), 3);

        Cart cart = new Cart();
        cart.add(paracetamol, 5);
        sales.checkout(cart, 20_000, cashier);

        List<Lot> lots = inventory.lotsOf(paracetamol.id());
        assertEquals(1, lots.size(), "el lote que caducaba antes debe agotarse primero");
        assertEquals(later.id(), lots.getFirst().id());
        assertEquals(8, lots.getFirst().quantity());
        assertTrue(lots.stream().noneMatch(l -> l.id() == sooner.id()));
    }

    @Test
    void neverSellsExpiredLots() {
        inventory.receiveLot(paracetamol.id(), "VIEJO", TODAY.plusDays(1), 10);
        Clock inTwoDays = Clock.offset(CLOCK, Duration.ofDays(2));
        InventoryService laterInventory = new InventoryService(db, inTwoDays);
        SalesService laterSales = new SalesService(db, inTwoDays);

        assertEquals(0, laterInventory.availableStock(paracetamol.id()));
        Cart cart = new Cart();
        cart.add(paracetamol, 1);
        assertThrows(AppException.class, () -> laterSales.checkout(cart, 10_000, cashier));
    }

    @Test
    void insufficientStockSavesNothing() {
        Product ibuprofeno = inventory.saveProduct(new Product(0, null, "Ibuprofeno", null, "400 mg", 4_000, 0, 0, false));
        inventory.receiveLot(paracetamol.id(), "A-1", TODAY.plusMonths(6), 10);
        inventory.receiveLot(ibuprofeno.id(), "I-1", TODAY.plusMonths(6), 1);

        Cart cart = new Cart();
        cart.add(paracetamol, 2);
        cart.add(ibuprofeno, 2);

        AppException error = assertThrows(AppException.class, () -> sales.checkout(cart, 100_000, cashier));
        assertTrue(error.getMessage().contains("Ibuprofeno"));
        assertEquals(10, inventory.availableStock(paracetamol.id()), "la venta fallida no debe descontar nada");
        assertEquals(0, countRows("sales"));
        assertEquals(0, countRows("sale_items"));
    }

    @Test
    void computesTotalsTaxAndChange() {
        Product crema = inventory.saveProduct(new Product(0, null, "Crema corporal", null, "400 ml", 11_600, 16, 0, false));
        inventory.receiveLot(paracetamol.id(), "A-1", TODAY.plusMonths(6), 10);
        inventory.receiveLot(crema.id(), "C-1", TODAY.plusMonths(6), 10);

        Cart cart = new Cart();
        cart.add(paracetamol, 2);   // 50.00, IVA 0%
        cart.add(crema, 1);         // 116.00, incluye 16.00 de IVA
        SaleReceipt receipt = sales.checkout(cart, 20_000, cashier);

        assertEquals(16_600, receipt.totalCents());
        assertEquals(1_600, receipt.taxCents());
        assertEquals(15_000, receipt.subtotalCents());
        assertEquals(3_400, receipt.changeCents());
        assertTrue(receipt.toText().contains("Cajero Uno"));
    }

    @Test
    void rejectsPaymentBelowTotal() {
        inventory.receiveLot(paracetamol.id(), "A-1", TODAY.plusMonths(6), 10);
        Cart cart = new Cart();
        cart.add(paracetamol, 1);
        assertThrows(AppException.class, () -> sales.checkout(cart, 2_000, cashier));
        assertEquals(10, inventory.availableStock(paracetamol.id()));
    }

    @Test
    void rejectsDuplicateBarcode() {
        Product copy = new Product(0, "750100000001", "Otro", null, null, 100, 0, 0, false);
        assertThrows(AppException.class, () -> inventory.saveProduct(copy));
    }

    private int countRows(String table) {
        return db.query(c -> {
            try (var s = c.createStatement(); var rs = s.executeQuery("SELECT COUNT(*) FROM " + table)) {
                return rs.getInt(1);
            }
        });
    }
}
