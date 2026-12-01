package com.farmaciamaya.ui;

import javafx.beans.property.SimpleStringProperty;
import javafx.scene.control.TableColumn;

import java.util.function.Function;

/** Atajos para crear columnas de tablas de solo lectura. */
final class Columns {

    private Columns() {
    }

    static <T> TableColumn<T, String> text(String title, double width, Function<T, String> value) {
        TableColumn<T, String> column = new TableColumn<>(title);
        column.setPrefWidth(width);
        column.setCellValueFactory(cell -> new SimpleStringProperty(value.apply(cell.getValue())));
        return column;
    }

    /** Columna alineada a la derecha, para cantidades e importes. */
    static <T> TableColumn<T, String> number(String title, double width, Function<T, String> value) {
        TableColumn<T, String> column = text(title, width, value);
        column.getStyleClass().add("num");
        return column;
    }

    static String orEmpty(String s) {
        return s == null ? "" : s;
    }
}
