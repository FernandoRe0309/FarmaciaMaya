package com.farmaciamaya.service;

import com.farmaciamaya.db.Database;
import com.farmaciamaya.model.Cart;
import com.farmaciamaya.model.PaymentMethod;
import com.farmaciamaya.model.Product;
import com.farmaciamaya.model.ProductStock;
import com.farmaciamaya.model.Purchases.LineInput;
import com.farmaciamaya.model.Purchases.Profit;
import com.farmaciamaya.model.Purchases.PurchaseDetail;
import com.farmaciamaya.model.Purchases.Supplier;
import com.farmaciamaya.model.Role;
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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PurchaseServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 4);
    private static final Clock CLOCK = Clock.fixed(
            TODAY.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault());

    private Database db;
    private InventoryService inventory;
    private PurchaseService purchases;
    private User admin;
    private Supplier nadro;
    private Product paracetamol;   // precio 25.00, IVA 0%
    private Product crema;         // precio 116.00 con IVA 16% → 100.00 sin IVA

    @BeforeEach
    void setUp() {
        db = Database.inMemory();
        inventory = new InventoryService(db, CLOCK);
        purchases = new PurchaseService(db, CLOCK);
        admin = new UserService(db).createUser("admin", "Admin", "contraseña1", Role.ADMIN);
        nadro = purchases.saveSupplier(new Supplier(0, "Distribuidora del Centro", "DCE010101AB1", null, null, null, true));
        paracetamol = inventory.saveProduct(new Product(0, null, "Paracetamol", null, "500 mg", 2_500, 0, 0, false));
        crema = inventory.saveProduct(new Product(0, null, "Crema", null, null, 11_600, 16, 0, false));
    }

    @AfterEach
    void tearDown() {
        db.close();
    }

    @Test
    void registersAPurchaseWithLotsAndCosts() {
        long id = purchases.registerPurchase(nadro.id(), "F-1001", List.of(
                line(paracetamol, "P1", 6, 10, 1_000),
                line(crema, "C1", 12, 4, 6_000)), admin);

        PurchaseDetail detail = purchases.purchaseDetail(id).orElseThrow();
        assertEquals(34_000, detail.header().totalCostCents());
        assertEquals(2, detail.header().lineCount());
        assertEquals(14, detail.header().pieces());
        assertEquals("Distribuidora del Centro", detail.header().supplierName());
        assertEquals(10, inventory.availableStock(paracetamol.id()));

        ProductStock stock = stock("Paracetamol");
        assertEquals(1_000, stock.lastCostCents());
        assertEquals(60.0, stock.marginPercent(), "(25 − 10) / 25");
        assertEquals(40.0, stock("Crema").marginPercent(), "(100 − 60) / 100, el precio se toma sin IVA");
        assertEquals(1, purchases.listPurchases(TODAY, TODAY).size());
    }

    @Test
    void rejectsTheSameInvoiceTwice() {
        purchases.registerPurchase(nadro.id(), "F-1001", List.of(line(paracetamol, "P1", 6, 10, 1_000)), admin);
        AppException error = assertThrows(AppException.class, () -> purchases.registerPurchase(
                nadro.id(), "f-1001", List.of(line(paracetamol, "P2", 6, 10, 1_000)), admin));
        assertTrue(error.getMessage().contains("ya se registró"));
        assertEquals(10, inventory.availableStock(paracetamol.id()), "la entrada repetida no suma inventario");

        // Sin número de factura sí se permiten varias (por ejemplo, remisiones sin folio)
        purchases.registerPurchase(nadro.id(), null, List.of(line(paracetamol, "P3", 6, 1, 1_000)), admin);
        purchases.registerPurchase(nadro.id(), " ", List.of(line(paracetamol, "P4", 6, 1, 1_000)), admin);
        assertEquals(12, inventory.availableStock(paracetamol.id()));
    }

    @Test
    void anInvalidLineSavesNothing() {
        List<LineInput> lines = List.of(
                line(paracetamol, "P1", 6, 10, 1_000),
                new LineInput(crema, "C1", TODAY.minusDays(1), 4, 6_000));
        AppException error = assertThrows(AppException.class,
                () -> purchases.registerPurchase(nadro.id(), "F-1", lines, admin));
        assertTrue(error.getMessage().contains("Crema"));
        assertEquals(0, inventory.availableStock(paracetamol.id()));
        assertTrue(purchases.listPurchases(TODAY, TODAY).isEmpty());
    }

    @Test
    void validatesSuppliers() {
        assertThrows(AppException.class, () ->
                purchases.saveSupplier(new Supplier(0, " ", null, null, null, null, true)));
        assertThrows(AppException.class, () ->
                purchases.saveSupplier(new Supplier(0, "Otro", "NO-ES-RFC", null, null, null, true)));
        assertThrows(AppException.class, () ->
                purchases.saveSupplier(new Supplier(0, "Otro", null, null, "sin-arroba", null, true)));
        assertThrows(AppException.class, () ->
                purchases.saveSupplier(new Supplier(0, "distribuidora del centro", null, null, null, null, true)),
                "nombre repetido sin importar mayúsculas");

        purchases.setSupplierActive(nadro.id(), false);
        assertTrue(purchases.listSuppliers(false).isEmpty());
        assertThrows(AppException.class, () -> purchases.registerPurchase(
                nadro.id(), null, List.of(line(paracetamol, "P1", 6, 1, 1_000)), admin), "proveedor inactivo");
    }

    @Test
    void profitUsesTheCostOfTheLotEachPieceCameFrom() {
        // Lote viejo más barato (caduca antes, se vende primero) y lote nuevo más caro
        purchases.registerPurchase(nadro.id(), "F-1", List.of(line(paracetamol, "VIEJO", 3, 2, 1_000)), admin);
        purchases.registerPurchase(nadro.id(), "F-2", List.of(line(paracetamol, "NUEVO", 12, 10, 1_500)), admin);

        Cart cart = new Cart();
        cart.add(paracetamol, 3);   // 2 del lote VIEJO a 10.00 + 1 del NUEVO a 15.00
        long saleId = new SalesService(db, CLOCK).checkout(cart, 7_500, admin).saleId();

        Profit profit = purchases.profit(TODAY, TODAY);
        assertEquals(7_500, profit.revenueCents());
        assertEquals(3_500, profit.costCents());
        assertEquals(4_000, profit.profitCents());
        assertEquals(53.3, profit.marginPercent());
        assertEquals(0, profit.piecesWithoutCost());

        // Al devolver la pieza del lote NUEVO, su venta y su costo salen de la utilidad
        ReturnService returns = new ReturnService(db, CLOCK);
        long newLotItem = returns.findSale(saleId).orElseThrow().lines().stream()
                .filter(l -> l.lotNumber().equals("NUEVO")).findFirst().orElseThrow().saleItemId();
        returns.registerReturn(saleId, Map.of(newLotItem, 1), "Prueba", true, PaymentMethod.EFECTIVO, admin, admin);
        Profit after = purchases.profit(TODAY, TODAY);
        assertEquals(5_000, after.revenueCents());
        assertEquals(2_000, after.costCents());
    }

    @Test
    void profitExcludesLotsWithoutCost() {
        inventory.receiveLot(paracetamol.id(), "SIN-COSTO", TODAY.plusMonths(6), 5);
        Cart cart = new Cart();
        cart.add(paracetamol, 2);
        new SalesService(db, CLOCK).checkout(cart, 5_000, admin);

        Profit profit = purchases.profit(TODAY, TODAY);
        assertEquals(2, profit.piecesWithoutCost());
        assertNull(profit.marginPercent());
        assertNull(stock("Paracetamol").lastCostCents());
    }

    private static LineInput line(Product product, String lot, int monthsToExpiry, int qty, long unitCost) {
        return new LineInput(product, lot, TODAY.plusMonths(monthsToExpiry), qty, unitCost);
    }

    private ProductStock stock(String name) {
        return inventory.listProducts(name).getFirst();
    }
}
