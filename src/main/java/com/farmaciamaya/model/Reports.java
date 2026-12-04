package com.farmaciamaya.model;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

import static com.farmaciamaya.model.PrintText.center;
import static com.farmaciamaya.model.PrintText.rule;
import static com.farmaciamaya.model.PrintText.spread;
import static com.farmaciamaya.model.PrintText.truncate;

/** Tipos de datos de los reportes de ventas. */
public final class Reports {

    private Reports() {
    }

    /**
     * Totales de un periodo. Las ventas cuentan por la fecha de la venta y las devoluciones
     * por la fecha en que se hicieron (que es cuando sale el dinero de la caja).
     */
    public record Summary(int salesCount, long subtotalCents, long taxCents, long totalCents,
                          int returnsCount, long refundCents, long refundTaxCents) {
        public static final Summary EMPTY = new Summary(0, 0, 0, 0, 0, 0, 0);

        public long averageTicketCents() {
            return salesCount == 0 ? 0 : Math.round((double) totalCents / salesCount);
        }

        /** Ventas menos devoluciones: lo que de verdad entró. */
        public long netTotalCents() {
            return totalCents - refundCents;
        }

        public long netTaxCents() {
            return taxCents - refundTaxCents;
        }
    }

    public record DaySales(LocalDate day, int salesCount, long totalCents) {
    }

    public record ProductSales(String product, int quantity, long totalCents) {
    }

    public record CashierSales(String cashier, int salesCount, long totalCents) {
    }

    /** Cobrado y reembolsado con una forma de pago en el periodo. */
    public record MethodTotal(PaymentMethod method, long collectedCents, long refundedCents) {
        public long netCents() {
            return collectedCents - refundedCents;
        }
    }

    /**
     * Corte de caja de un cajero en un día. El efectivo esperado en caja es lo cobrado en efectivo
     * menos los reembolsos en efectivo; tarjeta y transferencia se concilian con la terminal y el banco.
     */
    public record CashCount(
            LocalDate day,
            String cashier,
            LocalDateTime generatedAt,
            Summary summary,
            LocalDateTime firstSale,
            LocalDateTime lastSale,
            List<MethodTotal> byMethod,
            List<ProductSales> products) {

        public MethodTotal method(PaymentMethod method) {
            return byMethod.stream().filter(m -> m.method() == method).findFirst()
                    .orElse(new MethodTotal(method, 0, 0));
        }

        public long expectedCashCents() {
            return method(PaymentMethod.EFECTIVO).netCents();
        }

        private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

        public String toText() {
            StringBuilder sb = new StringBuilder();
            sb.append(center("FARMACIA MAYA")).append('\n');
            sb.append(center("CORTE DE CAJA")).append('\n');
            sb.append(rule()).append('\n');
            sb.append(spread("Fecha", day.format(DATE))).append('\n');
            sb.append(spread("Cajero", truncate(cashier, PrintText.WIDTH - 8))).append('\n');
            if (firstSale != null) {
                sb.append(spread("Primera venta", firstSale.format(TIME))).append('\n');
                sb.append(spread("Última venta", lastSale.format(TIME))).append('\n');
            }
            sb.append(rule()).append('\n');
            sb.append(spread("Ventas", String.valueOf(summary.salesCount()))).append('\n');
            sb.append(spread("Subtotal", Money.format(summary.subtotalCents()))).append('\n');
            sb.append(spread("IVA", Money.format(summary.taxCents()))).append('\n');
            sb.append(spread("TOTAL VENDIDO", Money.format(summary.totalCents()))).append('\n');
            if (summary.returnsCount() > 0) {
                sb.append(spread("Devoluciones (" + summary.returnsCount() + ")",
                        "-" + Money.format(summary.refundCents()))).append('\n');
                sb.append(spread("VENTA NETA", Money.format(summary.netTotalCents()))).append('\n');
            }
            sb.append(rule()).append('\n');
            sb.append("Por forma de pago").append('\n');
            for (PaymentMethod m : PaymentMethod.values()) {
                MethodTotal t = method(m);
                sb.append(spread("  " + m.label(), Money.format(t.collectedCents()))).append('\n');
                if (t.refundedCents() > 0) {
                    sb.append(spread("  Reembolsos " + m.label().toLowerCase(),
                            "-" + Money.format(t.refundedCents()))).append('\n');
                }
            }
            sb.append(rule()).append('\n');
            sb.append(spread("EFECTIVO ESPERADO", Money.format(expectedCashCents()))).append('\n');
            sb.append(spread("Tarjeta (vs. terminal)", Money.format(method(PaymentMethod.TARJETA).netCents()))).append('\n');
            sb.append(spread("Transferencias (vs. banco)",
                    Money.format(method(PaymentMethod.TRANSFERENCIA).netCents()))).append('\n');
            if (!products.isEmpty()) {
                sb.append(rule()).append('\n');
                sb.append("Productos vendidos").append('\n');
                for (ProductSales p : products) {
                    String left = p.quantity() + " x " + p.product();
                    sb.append(spread(truncate(left, PrintText.WIDTH - 13), Money.format(p.totalCents()))).append('\n');
                }
            }
            sb.append(rule()).append('\n');
            sb.append("Generado: ").append(generatedAt.format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))).append('\n');
            sb.append('\n').append("Firma: ____________________________").append('\n');
            return sb.toString();
        }
    }
}
