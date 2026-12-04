package com.farmaciamaya.service;

import com.farmaciamaya.db.Database;
import com.farmaciamaya.model.Cart;
import com.farmaciamaya.model.Payment;
import com.farmaciamaya.model.PaymentMethod;
import com.farmaciamaya.model.Product;
import com.farmaciamaya.model.Reports.CashCount;
import com.farmaciamaya.model.Returns.SaleDetail;
import com.farmaciamaya.model.Role;
import com.farmaciamaya.model.SaleReceipt;
import com.farmaciamaya.model.User;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PaymentTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 3);
    private static final Clock CLOCK = Clock.fixed(
            TODAY.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault());

    private Database db;
    private InventoryService inventory;
    private SalesService sales;
    private User admin;
    private User cajero;
    private Product producto;

    @BeforeEach
    void setUp() {
        db = Database.inMemory();
        inventory = new InventoryService(db, CLOCK);
        sales = new SalesService(db, CLOCK);
        UserService users = new UserService(db);
        admin = users.createUser("admin", "Admin", "contraseña1", Role.ADMIN);
        cajero = users.createUser("caja1", "Cajero Uno", "contraseña1", Role.CAJERO);
        producto = inventory.saveProduct(new Product(0, null, "Vitamina C", null, null, 10_000, 0, 0, false));
        inventory.receiveLot(producto.id(), "V1", TODAY.plusYears(1), 100);
    }

    @AfterEach
    void tearDown() {
        db.close();
    }

    @Test
    void cardPaymentHasNoChange() {
        SaleReceipt receipt = sales.checkout(cart(1), List.of(new Payment(PaymentMethod.TARJETA, 10_000, "4321")),
                0, cajero);
        assertEquals(0, receipt.changeCents());
        assertEquals(1, receipt.payments().size());
        assertTrue(receipt.toText().contains("Tarjeta (4321)"));
        assertTrue(!receipt.toText().contains("Cambio"), "sin efectivo no hay cambio en el ticket");
    }

    @Test
    void mixedPaymentGivesChangeOnlyFromCash() {
        // Total 300: 100 con tarjeta, 50 por transferencia y el cliente entrega 200 en efectivo para los 150 restantes
        SaleReceipt receipt = sales.checkout(cart(3), List.of(
                new Payment(PaymentMethod.TARJETA, 10_000, null),
                new Payment(PaymentMethod.TRANSFERENCIA, 5_000, "F-77")), 20_000, cajero);
        assertEquals(5_000, receipt.changeCents());
        assertEquals(3, receipt.payments().size());
        Payment cash = receipt.payments().getLast();
        assertEquals(PaymentMethod.EFECTIVO, cash.method());
        assertEquals(15_000, cash.amountCents(), "en efectivo se registra lo aplicado, sin el cambio");
    }

    @Test
    void rejectsElectronicPaymentsAboveTotal() {
        AppException error = assertThrows(AppException.class, () -> sales.checkout(cart(1),
                List.of(new Payment(PaymentMethod.TARJETA, 15_000, null)), 0, cajero));
        assertTrue(error.getMessage().contains("no se puede dar cambio"));
        assertEquals(100, inventory.availableStock(producto.id()), "no se registró nada");
    }

    @Test
    void rejectsIncompletePayment() {
        AppException error = assertThrows(AppException.class, () -> sales.checkout(cart(3),
                List.of(new Payment(PaymentMethod.TARJETA, 10_000, null)), 10_000, cajero));
        assertTrue(error.getMessage().contains("Faltan $100.00"));
    }

    @Test
    void cashCountSeparatesMethodsAndOnlyCashRefundsReduceCash() {
        sales.checkout(cart(1), 10_000, cajero);                                                     // efectivo 100
        long cardSale = sales.checkout(cart(2), List.of(new Payment(PaymentMethod.TARJETA, 20_000, "1111")),
                0, cajero).saleId();                                                                    // tarjeta 200
        sales.checkout(cart(1), List.of(new Payment(PaymentMethod.TRANSFERENCIA, 10_000, null)), 0, cajero);

        ReturnService returns = new ReturnService(db, CLOCK);
        SaleDetail detail = returns.findSale(cardSale).orElseThrow();
        assertEquals(PaymentMethod.TARJETA, detail.suggestedRefundMethod());
        returns.registerReturn(cardSale, Map.of(detail.lines().getFirst().saleItemId(), 1), "Cliente se arrepintió",
                true, PaymentMethod.TARJETA, cajero, admin);

        CashCount count = new ReportService(db, CLOCK).cashCount(cajero, TODAY);
        assertEquals(10_000, count.expectedCashCents(), "el reembolso a tarjeta no sale de la caja");
        assertEquals(20_000, count.method(PaymentMethod.TARJETA).collectedCents());
        assertEquals(10_000, count.method(PaymentMethod.TARJETA).refundedCents());
        assertEquals(10_000, count.method(PaymentMethod.TRANSFERENCIA).netCents());
        String text = count.toText();
        assertTrue(text.contains("EFECTIVO ESPERADO"));
        assertTrue(text.contains("Reembolsos tarjeta"));
    }

    @Test
    void cashRefundReducesExpectedCash() {
        long saleId = sales.checkout(cart(2), 20_000, cajero).saleId();
        ReturnService returns = new ReturnService(db, CLOCK);
        long itemId = returns.findSale(saleId).orElseThrow().lines().getFirst().saleItemId();
        returns.registerReturn(saleId, Map.of(itemId, 1), "Equivocación", true, PaymentMethod.EFECTIVO, cajero, admin);

        assertEquals(10_000, new ReportService(db, CLOCK).cashCount(cajero, TODAY).expectedCashCents());
    }

    private Cart cart(int quantity) {
        Cart cart = new Cart();
        cart.add(producto, quantity);
        return cart;
    }
}
