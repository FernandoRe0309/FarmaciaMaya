package com.farmaciamaya.model;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Tipos de datos de proveedores y entradas de mercancía. */
public final class Purchases {

    private Purchases() {
    }

    /** Proveedor. Un id de 0 indica uno que todavía no se ha guardado. */
    public record Supplier(long id, String name, String rfc, String phone, String email, String contact,
                           boolean active) {

        @Override
        public String toString() {
            return name;
        }
    }

    /** Renglón que se captura en una entrada: un lote de un producto con su costo por pieza sin IVA. */
    public record LineInput(Product product, String lotNumber, LocalDate expiryDate, int quantity,
                            long unitCostCents) {

        public long totalCents() {
            return unitCostCents * quantity;
        }
    }

    /** Entrada registrada, para listados. */
    public record PurchaseRow(long id, LocalDateTime receivedAt, String supplierName, String invoiceNumber,
                              int lineCount, int pieces, long totalCostCents, String userName) {
    }

    public record PurchaseLine(String product, String lotNumber, LocalDate expiryDate, int quantity,
                               long unitCostCents) {

        public long totalCents() {
            return unitCostCents * quantity;
        }
    }

    public record PurchaseDetail(PurchaseRow header, List<PurchaseLine> lines) {
    }

    /**
     * Utilidad bruta de un periodo: venta sin IVA menos costo sin IVA de las piezas vendidas (ya sin devoluciones).
     * Solo incluye piezas de lotes con costo conocido; {@code piecesWithoutCost} son las que no se pudieron calcular.
     */
    public record Profit(long revenueCents, long costCents, int piecesWithoutCost) {

        public static final Profit EMPTY = new Profit(0, 0, 0);

        public long profitCents() {
            return revenueCents - costCents;
        }

        /** Margen sobre la venta, en porcentaje con un decimal; null si no hay ventas con costo. */
        public Double marginPercent() {
            return revenueCents == 0 ? null : Math.round(profitCents() * 1000.0 / revenueCents) / 10.0;
        }
    }

    /** Margen de un precio con IVA frente a un costo sin IVA, en porcentaje con un decimal. */
    public static Double margin(long priceWithTaxCents, int taxRate, Long unitCostCents) {
        if (unitCostCents == null) {
            return null;
        }
        long net = priceWithTaxCents - Money.taxIncluded(priceWithTaxCents, taxRate);
        return net == 0 ? null : Math.round((net - unitCostCents) * 1000.0 / net) / 10.0;
    }
}
