package com.farmaciamaya.model;

/** Ayudas para armar textos de ancho fijo (tickets y cortes) para impresoras térmicas. */
public final class PrintText {

    /** 40 columnas caben en papel de 58 mm y de 80 mm. */
    public static final int WIDTH = 40;

    private PrintText() {
    }

    /** Texto a la izquierda y a la derecha de la misma línea. */
    public static String spread(String left, String right) {
        int gap = Math.max(1, WIDTH - left.length() - right.length());
        return left + " ".repeat(gap) + right;
    }

    public static String center(String text) {
        return " ".repeat(Math.max(0, (WIDTH - text.length()) / 2)) + text;
    }

    public static String rule() {
        return "-".repeat(WIDTH);
    }

    public static String truncate(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max - 1) + "…";
    }
}
