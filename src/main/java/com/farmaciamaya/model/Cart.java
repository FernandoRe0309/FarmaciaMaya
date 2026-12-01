package com.farmaciamaya.model;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Venta en curso en el punto de venta. */
public final class Cart {

    public record Line(Product product, int quantity) {
        public long totalCents() {
            return product.priceCents() * quantity;
        }

        public long taxCents() {
            return Money.taxIncluded(totalCents(), product.taxRate());
        }
    }

    private final Map<Long, Line> lines = new LinkedHashMap<>();

    public void add(Product product, int quantity) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("La cantidad debe ser mayor que cero");
        }
        lines.merge(product.id(), new Line(product, quantity),
                (old, added) -> new Line(old.product(), old.quantity() + added.quantity()));
    }

    public void setQuantity(long productId, int quantity) {
        Line line = lines.get(productId);
        if (line == null) {
            return;
        }
        if (quantity <= 0) {
            lines.remove(productId);
        } else {
            lines.put(productId, new Line(line.product(), quantity));
        }
    }

    public void remove(long productId) {
        lines.remove(productId);
    }

    public void clear() {
        lines.clear();
    }

    public List<Line> lines() {
        return List.copyOf(lines.values());
    }

    public boolean isEmpty() {
        return lines.isEmpty();
    }

    public int quantityOf(long productId) {
        Line line = lines.get(productId);
        return line == null ? 0 : line.quantity();
    }

    public long totalCents() {
        return lines.values().stream().mapToLong(Line::totalCents).sum();
    }

    public long taxCents() {
        return lines.values().stream().mapToLong(Line::taxCents).sum();
    }

    public long subtotalCents() {
        return totalCents() - taxCents();
    }

    public boolean requiresPrescription() {
        return lines.values().stream().anyMatch(l -> l.product().requiresPrescription());
    }
}
