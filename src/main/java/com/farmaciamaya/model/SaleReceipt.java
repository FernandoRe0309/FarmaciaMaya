package com.farmaciamaya.model;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** Datos de una venta ya registrada, para mostrar o imprimir el ticket. */
public record SaleReceipt(
        long saleId,
        LocalDateTime createdAt,
        String cashierName,
        List<Line> lines,
        long subtotalCents,
        long taxCents,
        long totalCents,
        long paidCents,
        long changeCents) {

    public record Line(String description, int quantity, long unitPriceCents, long totalCents) {
    }

    private static final int WIDTH = 40;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    /** Ticket en texto de ancho fijo, apto para impresoras térmicas de 58/80 mm. */
    public String toText() {
        StringBuilder sb = new StringBuilder();
        sb.append(center("FARMACIA MAYA")).append('\n');
        sb.append(spread("Ticket #" + saleId, createdAt.format(DATE))).append('\n');
        sb.append("Atendió: ").append(cashierName).append('\n');
        sb.append("-".repeat(WIDTH)).append('\n');
        for (Line line : lines) {
            String description = line.quantity() + " x " + line.description();
            sb.append(spread(truncate(description, WIDTH - 13), Money.format(line.totalCents()))).append('\n');
            if (line.quantity() > 1) {
                sb.append("    c/u ").append(Money.format(line.unitPriceCents())).append('\n');
            }
        }
        sb.append("-".repeat(WIDTH)).append('\n');
        sb.append(spread("Subtotal", Money.format(subtotalCents))).append('\n');
        sb.append(spread("IVA", Money.format(taxCents))).append('\n');
        sb.append(spread("TOTAL", Money.format(totalCents))).append('\n');
        sb.append(spread("Pagó", Money.format(paidCents))).append('\n');
        sb.append(spread("Cambio", Money.format(changeCents))).append('\n');
        sb.append("-".repeat(WIDTH)).append('\n');
        sb.append(center("¡Gracias por su compra!")).append('\n');
        return sb.toString();
    }

    private static String spread(String left, String right) {
        int gap = Math.max(1, WIDTH - left.length() - right.length());
        return left + " ".repeat(gap) + right;
    }

    private static String center(String text) {
        return " ".repeat(Math.max(0, (WIDTH - text.length()) / 2)) + text;
    }

    private static String truncate(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max - 1) + "…";
    }
}
