package com.farmaciamaya.model;

import java.time.LocalDate;

/**
 * Producto con su situación de inventario.
 *
 * @param stock       unidades vendibles (de lotes sin caducar)
 * @param nextExpiry  caducidad más próxima de un lote con existencias, o null
 * @param expiredQty  unidades en lotes ya caducados (hay que retirarlas)
 */
public record ProductStock(Product product, int stock, LocalDate nextExpiry, int expiredQty) {

    public boolean isLowStock() {
        return stock <= product.minStock();
    }

    public boolean expiresWithin(LocalDate today, int days) {
        return nextExpiry != null && !nextExpiry.isAfter(today.plusDays(days));
    }
}
