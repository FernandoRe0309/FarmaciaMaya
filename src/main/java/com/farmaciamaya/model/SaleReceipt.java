package com.farmaciamaya.model;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

import static com.farmaciamaya.model.PrintText.center;
import static com.farmaciamaya.model.PrintText.rule;
import static com.farmaciamaya.model.PrintText.spread;
import static com.farmaciamaya.model.PrintText.truncate;

/** Datos de una venta ya registrada, para mostrar o imprimir el ticket. */
public record SaleReceipt(
        long saleId,
        LocalDateTime createdAt,
        String cashierName,
        List<Line> lines,
        long subtotalCents,
        long taxCents,
        long totalCents,
        List<Payment> payments,
        long cashTenderedCents,
        long changeCents) {

    public record Line(String description, int quantity, long unitPriceCents, long totalCents) {
    }

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    /** Ticket en texto de ancho fijo, apto para impresoras térmicas de 58/80 mm. */
    public String toText() {
        StringBuilder sb = new StringBuilder();
        sb.append(center("FARMACIA MAYA")).append('\n');
        sb.append(spread("Ticket #" + saleId, createdAt.format(DATE))).append('\n');
        sb.append("Atendió: ").append(cashierName).append('\n');
        sb.append(rule()).append('\n');
        for (Line line : lines) {
            String description = line.quantity() + " x " + line.description();
            sb.append(spread(truncate(description, PrintText.WIDTH - 13), Money.format(line.totalCents()))).append('\n');
            if (line.quantity() > 1) {
                sb.append("    c/u ").append(Money.format(line.unitPriceCents())).append('\n');
            }
        }
        sb.append(rule()).append('\n');
        sb.append(spread("Subtotal", Money.format(subtotalCents))).append('\n');
        sb.append(spread("IVA", Money.format(taxCents))).append('\n');
        sb.append(spread("TOTAL", Money.format(totalCents))).append('\n');
        for (Payment p : payments) {
            if (p.method() != PaymentMethod.EFECTIVO) {
                sb.append(spread(truncate(p.describe(), PrintText.WIDTH - 13), Money.format(p.amountCents()))).append('\n');
            }
        }
        if (cashTenderedCents > 0) {
            sb.append(spread("Efectivo recibido", Money.format(cashTenderedCents))).append('\n');
            sb.append(spread("Cambio", Money.format(changeCents))).append('\n');
        }
        sb.append(rule()).append('\n');
        sb.append(center("¡Gracias por su compra!")).append('\n');
        return sb.toString();
    }
}
