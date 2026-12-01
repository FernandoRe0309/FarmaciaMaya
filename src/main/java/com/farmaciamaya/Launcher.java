package com.farmaciamaya;

import javafx.application.Application;

/**
 * Punto de entrada. Está separado de {@link App} porque JavaFX no arranca desde una clase
 * que extiende Application cuando sus módulos van en el classpath.
 */
public final class Launcher {

    private Launcher() {
    }

    public static void main(String[] args) {
        Application.launch(App.class, args);
    }
}
