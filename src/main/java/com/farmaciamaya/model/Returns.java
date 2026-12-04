package com.farmaciamaya.model;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

import static com.farmaciamaya.model.PrintText.center;
import static com.farmaciamaya.model.PrintText.rule;
import static com.farmaciamaya.model.PrintText.spread;
import static com.farmaciamaya.model.PrintText.truncate;

/** Tipos de datos de devoluciones. */
public final class Returns {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private Returns() {
    }

    /** Venta registrada, con lo que ya se devolvió de cada renglón. */
    public record SaleDetail(long saleId, LocalDateTime createdAt, String cashierName, long totalCents,
                             long returnedCents, List<SaleLine> lines, List<Payment> payments) {

        public boolean fullyReturned() {
            return lines.stream().allMatch(l -> l.returnable() == 0);
        }

        /** Forma de reembolso sugerida: la misma con que se pagó, o efectivo si fue un pago mixto. */
        public PaymentMethod suggestedRefundMethod() {
            return payments.size() == 1 ? payments.getFirst().method() : PaymentMethod.EFECTIVO;
        }
    }

    /** Un renglón de la venta (producto y lote). */
    public record SaleLine(long saleItemId, String product, String lotNumber, int quantity,
                           int returnedQuantity, long unitPriceCents, int taxRate) {

        public int returnable() {
            return quantity - returnedQuantity;
        }
    }

    /** Venta en la lista de ventas de un día. */
    public record SaleRow(long saleId, LocalDateTime createdAt, String cashierName, long totalCents,
                          long returnedCents) {
    }

    public record ReturnLine(String product, int quantity, long totalCents) {
    }

    /** Nota de devolución ya registrada. */
    public record ReturnReceipt(long returnId, long saleId, LocalDateTime createdAt, String cashierName,
                                String authorizedByName, String reason, boolean restocked,
                                PaymentMethod refundMethod, List<ReturnLine> lines, long totalCents, long taxCents) {

        public String toText() {
            StringBuilder sb = new StringBuilder();
            sb.append(center("FARMACIA MAYA")).append('\n');
            sb.append(center("NOTA DE DEVOLUCIÓN")).append('\n');
            sb.append(spread("Devolución #" + returnId, createdAt.format(DATE_TIME))).append('\n');
            sb.append("Ticket original: #").append(saleId).append('\n');
            sb.append("Atendió: ").append(cashierName).append('\n');
            sb.append("Autorizó: ").append(authorizedByName).append('\n');
            sb.append(rule()).append('\n');
            for (ReturnLine line : lines) {
                String left = line.quantity() + " x " + line.product();
                sb.append(spread(truncate(left, PrintText.WIDTH - 13), Money.format(line.totalCents()))).append('\n');
            }
            sb.append(rule()).append('\n');
            sb.append(spread("IVA", Money.format(taxCents))).append('\n');
            sb.append(spread("TOTAL DEVUELTO", Money.format(totalCents))).append('\n');
            sb.append(spread("Reembolso en", refundMethod.label())).append('\n');
            sb.append(rule()).append('\n');
            sb.append("Motivo: ").append(reason).append('\n');
            sb.append(restocked ? "Productos regresados al inventario" : "Productos dados de baja (merma)").append('\n');
            sb.append('\n').append("Firma del cliente: _______________________").append('\n');
            return sb.toString();
        }
    }
}
