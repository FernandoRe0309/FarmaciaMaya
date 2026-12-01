package com.farmaciamaya.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.util.Locale;

/** Utilidades para importes guardados en centavos. */
public final class Money {

    private static final Locale MX = Locale.forLanguageTag("es-MX");

    private Money() {
    }

    public static String format(long cents) {
        NumberFormat format = NumberFormat.getCurrencyInstance(MX);
        return format.format(BigDecimal.valueOf(cents, 2));
    }

    /** Convierte un texto como "125", "125.5" o "$1,250.00" a centavos. */
    public static long parse(String text) {
        String clean = text == null ? "" : text.trim().replace("$", "").replace(",", "").replaceAll("[\\s\\u00A0]", "");
        if (clean.isEmpty()) {
            throw new IllegalArgumentException("Escribe un importe.");
        }
        try {
            BigDecimal value = new BigDecimal(clean);
            if (value.signum() < 0) {
                throw new IllegalArgumentException("El importe no puede ser negativo.");
            }
            return value.setScale(2, RoundingMode.HALF_UP).movePointRight(2).longValueExact();
        } catch (NumberFormatException | ArithmeticException e) {
            throw new IllegalArgumentException("Importe no válido: " + text);
        }
    }

    /** Parte de IVA contenida en un importe que ya lo incluye, redondeada al centavo. */
    public static long taxIncluded(long totalCents, int ratePercent) {
        if (ratePercent == 0) {
            return 0;
        }
        long divisor = 100L + ratePercent;
        return (totalCents * ratePercent + divisor / 2) / divisor;
    }
}
