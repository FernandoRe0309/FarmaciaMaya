package com.farmaciamaya.service;

import com.farmaciamaya.db.Database;
import com.farmaciamaya.model.Cart;
import com.farmaciamaya.model.Lot;
import com.farmaciamaya.model.PaymentMethod;
import com.farmaciamaya.model.Product;
import com.farmaciamaya.model.Reports.Summary;
import com.farmaciamaya.model.Returns.ReturnReceipt;
import com.farmaciamaya.model.Returns.SaleDetail;
import com.farmaciamaya.model.Returns.SaleLine;
import com.farmaciamaya.model.Role;
import com.farmaciamaya.model.SaleReceipt;
import com.farmaciamaya.model.User;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReturnServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 3);
    private static final Clock CLOCK = Clock.fixed(
            TODAY.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault());

    private Database db;
    private InventoryService inventory;
    private ReturnService returns;
    private User admin;
    private User cajero;
    private Product paracetamol;
    private Product crema;
    private Lot paracetamolLot;
    private long saleId;

    @BeforeEach
    void setUp() {
        db = Database.inMemory();
        inventory = new InventoryService(db, CLOCK);
        returns = new ReturnService(db, CLOCK);
        UserService users = new UserService(db);
        admin = users.createUser("admin", "Admin", "contraseña1", Role.ADMIN);
        cajero = users.createUser("caja1", "Cajero Uno", "contraseña1", Role.CAJERO);
        paracetamol = inventory.saveProduct(new Product(0, null, "Paracetamol", null, "500 mg", 2_500, 0, 0, false));
        crema = inventory.saveProduct(new Product(0, null, "Crema", null, null, 11_600, 16, 0, false));
        paracetamolLot = inventory.receiveLot(paracetamol.id(), "P1", TODAY.plusYears(1), 10);
        inventory.receiveLot(crema.id(), "C1", TODAY.plusYears(1), 10);

        Cart cart = new Cart();
        cart.add(paracetamol, 3);   // 75.00
        cart.add(crema, 1);         // 116.00 (16.00 IVA)
        SaleReceipt receipt = new SalesService(db, CLOCK).checkout(cart, 20_000, cajero);
        saleId = receipt.saleId();
    }

    @AfterEach
    void tearDown() {
        db.close();
    }

    @Test
    void partialReturnRestocksTheOriginalLot() {
        SaleLine line = lineOf("Paracetamol");
        assertEquals(7, inventory.availableStock(paracetamol.id()));

        ReturnReceipt receipt = returns.registerReturn(saleId, Map.of(line.saleItemId(), 2),
                "Cliente compró de más", true, PaymentMethod.EFECTIVO, cajero, admin);

        assertEquals(5_000, receipt.totalCents());
        assertEquals(0, receipt.taxCents());
        assertEquals(9, inventory.availableStock(paracetamol.id()));
        assertEquals(paracetamolLot.id(), inventory.lotsOf(paracetamol.id()).getFirst().id());
        assertEquals(2, lineOf("Paracetamol").returnedQuantity());
        assertTrue(receipt.toText().contains("NOTA DE DEVOLUCIÓN"));
    }

    @Test
    void discardedProductsDoNotReturnToStock() {
        SaleLine line = lineOf("Crema");
        ReturnReceipt receipt = returns.registerReturn(saleId, Map.of(line.saleItemId(), 1),
                "Empaque dañado", false, PaymentMethod.EFECTIVO, cajero, admin);

        assertEquals(11_600, receipt.totalCents());
        assertEquals(1_600, receipt.taxCents());
        assertEquals(9, inventory.availableStock(crema.id()), "la merma no vuelve al inventario");
        assertTrue(receipt.toText().contains("merma"));
    }

    @Test
    void cannotReturnMoreThanWasSold() {
        SaleLine line = lineOf("Paracetamol");
        returns.registerReturn(saleId, Map.of(line.saleItemId(), 2), "Primera", true, PaymentMethod.EFECTIVO, cajero, admin);

        AppException error = assertThrows(AppException.class, () ->
                returns.registerReturn(saleId, Map.of(line.saleItemId(), 2), "Segunda", true, PaymentMethod.EFECTIVO, cajero, admin));
        assertTrue(error.getMessage().contains("solo se pueden devolver 1"));
        assertEquals(9, inventory.availableStock(paracetamol.id()), "el intento fallido no cambia nada");
    }

    @Test
    void fullCancellation() {
        SaleDetail sale = returns.findSale(saleId).orElseThrow();
        Map<Long, Integer> all = new java.util.HashMap<>();
        sale.lines().forEach(l -> all.put(l.saleItemId(), l.returnable()));

        ReturnReceipt receipt = returns.registerReturn(saleId, all, "Cobro equivocado", true, PaymentMethod.EFECTIVO, admin, admin);

        assertEquals(sale.totalCents(), receipt.totalCents());
        SaleDetail after = returns.findSale(saleId).orElseThrow();
        assertTrue(after.fullyReturned());
        assertEquals(sale.totalCents(), after.returnedCents());
        assertEquals(10, inventory.availableStock(paracetamol.id()));
        assertEquals(10, inventory.availableStock(crema.id()));
    }

    @Test
    void requiresAdminReasonAndQuantities() {
        long itemId = lineOf("Paracetamol").saleItemId();
        assertThrows(AppException.class, () ->
                returns.registerReturn(saleId, Map.of(itemId, 1), "Motivo", true, PaymentMethod.EFECTIVO, cajero, cajero));
        assertThrows(AppException.class, () ->
                returns.registerReturn(saleId, Map.of(itemId, 1), "  ", true, PaymentMethod.EFECTIVO, cajero, admin));
        assertThrows(AppException.class, () ->
                returns.registerReturn(saleId, Map.of(itemId, 0), "Motivo", true, PaymentMethod.EFECTIVO, cajero, admin));
        assertThrows(AppException.class, () ->
                returns.registerReturn(saleId, Map.of(9_999L, 1), "Motivo", true, PaymentMethod.EFECTIVO, cajero, admin));
        assertThrows(AppException.class, () ->
                returns.registerReturn(9_999, Map.of(itemId, 1), "Motivo", true, PaymentMethod.EFECTIVO, cajero, admin));
    }

    @Test
    void cashCountAndReportsSubtractRefunds() {
        long itemId = lineOf("Crema").saleItemId();
        returns.registerReturn(saleId, Map.of(itemId, 1), "Cliente se arrepintió", true, PaymentMethod.EFECTIVO, cajero, admin);

        ReportService reports = new ReportService(db, CLOCK);
        Summary cashier = reports.cashCount(cajero, TODAY).summary();
        assertEquals(19_100, cashier.totalCents());
        assertEquals(11_600, cashier.refundCents());
        assertEquals(7_500, cashier.netTotalCents());
        assertEquals(0, cashier.netTaxCents());
        assertTrue(reports.cashCount(cajero, TODAY).toText().contains("Devoluciones (1)"));

        var top = reports.topProducts(TODAY, TODAY, 10);
        assertEquals(1, top.size(), "la crema devuelta ya no aparece como vendida");
        assertEquals("Paracetamol (500 mg)", top.getFirst().product());
    }

    @Test
    void authorizeAdminOnlyAcceptsActiveAdmins() {
        UserService users = new UserService(db);
        assertEquals(admin.id(), users.authorizeAdmin("admin", "contraseña1").id());
        assertThrows(AppException.class, () -> users.authorizeAdmin("caja1", "contraseña1"));
        assertThrows(AppException.class, () -> users.authorizeAdmin("admin", "incorrecta"));
    }

    @Test
    void listsSalesOfTheDay() {
        var sales = returns.salesOf(TODAY);
        assertEquals(1, sales.size());
        assertEquals(saleId, sales.getFirst().saleId());
        assertFalse(returns.salesOf(TODAY.minusDays(1)).iterator().hasNext());
    }

    private SaleLine lineOf(String productPrefix) {
        return returns.findSale(saleId).orElseThrow().lines().stream()
                .filter(l -> l.product().startsWith(productPrefix))
                .findFirst()
                .orElseThrow();
    }
}
