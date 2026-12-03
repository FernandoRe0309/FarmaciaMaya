package com.farmaciamaya.service;

import com.farmaciamaya.db.Database;
import com.farmaciamaya.model.Cart;
import com.farmaciamaya.model.Product;
import com.farmaciamaya.model.Reports.CashCount;
import com.farmaciamaya.model.Reports.ProductSales;
import com.farmaciamaya.model.Reports.Summary;
import com.farmaciamaya.model.Role;
import com.farmaciamaya.model.User;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReportServiceTest {

    private static final LocalDate DAY1 = LocalDate.of(2026, 12, 1);
    private static final LocalDate DAY2 = DAY1.plusDays(1);

    private Database db;
    private InventoryService inventory;
    private ReportService reports;
    private User ana;
    private User beto;
    private Product paracetamol;
    private Product crema;

    @BeforeEach
    void setUp() {
        db = Database.inMemory();
        inventory = new InventoryService(db, clockAt(DAY1, 9));
        reports = new ReportService(db, clockAt(DAY2, 21));
        UserService users = new UserService(db);
        ana = users.createUser("ana", "Ana López", "contraseña1", Role.CAJERO);
        beto = users.createUser("beto", "Beto Pérez", "contraseña1", Role.CAJERO);
        paracetamol = inventory.saveProduct(new Product(0, null, "Paracetamol", null, "500 mg", 2_500, 0, 0, false));
        crema = inventory.saveProduct(new Product(0, null, "Crema", null, null, 11_600, 16, 0, false));
        inventory.receiveLot(paracetamol.id(), "P1", DAY1.plusYears(1), 100);
        inventory.receiveLot(crema.id(), "C1", DAY1.plusYears(1), 100);

        sell(ana, DAY1, 10, paracetamol, 2);          // 50.00
        sell(ana, DAY1, 18, crema, 1);                // 116.00 (16.00 IVA)
        sell(beto, DAY1, 23, paracetamol, 1);         // 25.00, a las 23:59 del día 1
        sell(ana, DAY2, 8, paracetamol, 4);           // 100.00
    }

    @AfterEach
    void tearDown() {
        db.close();
    }

    @Test
    void summarizesARangeOfDays() {
        Summary day1 = reports.summary(DAY1, DAY1);
        assertEquals(3, day1.salesCount());
        assertEquals(19_100, day1.totalCents());
        assertEquals(1_600, day1.taxCents());
        assertEquals(17_500, day1.subtotalCents());
        assertEquals(6_367, day1.averageTicketCents());

        assertEquals(4, reports.summary(DAY1, DAY2).salesCount());
        assertEquals(Summary.EMPTY, reports.summary(DAY2.plusDays(1), DAY2.plusDays(5)));
    }

    @Test
    void groupsByDayProductAndCashier() {
        var days = reports.byDay(DAY1, DAY2);
        assertEquals(2, days.size());
        assertEquals(DAY1, days.get(0).day());
        assertEquals(19_100, days.get(0).totalCents());
        assertEquals(10_000, days.get(1).totalCents());

        List<ProductSales> top = reports.topProducts(DAY1, DAY2, 10);
        assertEquals("Paracetamol (500 mg)", top.getFirst().product());
        assertEquals(7, top.getFirst().quantity());
        assertEquals(17_500, top.getFirst().totalCents());

        var cashiers = reports.byCashier(DAY1, DAY2);
        assertEquals("Ana López", cashiers.getFirst().cashier());
        assertEquals(3, cashiers.getFirst().salesCount());
        assertEquals(26_600, cashiers.getFirst().totalCents());
    }

    @Test
    void cashCountOnlyIncludesThatCashierAndDay() {
        CashCount count = reports.cashCount(ana, DAY1);
        assertEquals(2, count.summary().salesCount());
        assertEquals(16_600, count.summary().totalCents());
        assertEquals(10, count.firstSale().getHour());
        assertEquals(18, count.lastSale().getHour());
        assertEquals(2, count.products().size());
        String text = count.toText();
        assertTrue(text.contains("CORTE DE CAJA"));
        assertTrue(text.contains("Ana López"));
        assertTrue(text.contains("$166.00"));
    }

    @Test
    void cashCountWithoutSales() {
        CashCount count = reports.cashCount(beto, DAY2);
        assertEquals(0, count.summary().salesCount());
        assertNull(count.firstSale());
        assertTrue(count.toText().contains("$0.00"));
    }

    @Test
    void rejectsInvertedRange() {
        assertThrows(AppException.class, () -> reports.summary(DAY2, DAY1));
    }

    private void sell(User cashier, LocalDate day, int hour, Product product, int quantity) {
        Cart cart = new Cart();
        cart.add(product, quantity);
        int minute = hour == 23 ? 59 : 0;
        Clock clock = Clock.fixed(day.atTime(hour, minute).atZone(ZoneId.systemDefault()).toInstant(),
                ZoneId.systemDefault());
        new SalesService(db, clock).checkout(cart, cart.totalCents(), cashier);
    }

    private static Clock clockAt(LocalDate day, int hour) {
        return Clock.fixed(day.atTime(hour, 0).atZone(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault());
    }
}
