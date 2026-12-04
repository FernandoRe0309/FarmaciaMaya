package com.farmaciamaya.model;

import java.time.LocalDate;

/**
 * Producto con su situación de inventario.
 *
 * @param stock         unidades vendibles (de lotes sin caducar)
 * @param nextExpiry    caducidad más próxima de un lote con existencias, o null
 * @param expiredQty    unidades en lotes ya caducados (hay que retirarlas)
 * @param lastCostCents costo por pieza sin IVA de la entrada más reciente, o null si no hay costo registrado
 */
public record ProductStock(Product product, int stock, LocalDate nextExpiry, int expiredQty, Long lastCostCents) {

    public boolean isLowStock() {
        return stock <= product.minStock();
    }

    public boolean expiresWithin(LocalDate today, int days) {
        return nextExpiry != null && !nextExpiry.isAfter(today.plusDays(days));
    }

    /** Margen del precio actual frente al último costo, en porcentaje; null si no hay costo. */
    public Double marginPercent() {
        return Purchases.margin(product.priceCents(), product.taxRate(), lastCostCents);
    }
}
