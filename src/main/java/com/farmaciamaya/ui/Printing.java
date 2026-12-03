package com.farmaciamaya.ui;

import javafx.print.PageLayout;
import javafx.print.PrinterJob;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.TextArea;
import javafx.scene.layout.VBox;
import javafx.scene.text.Font;
import javafx.scene.text.Text;
import javafx.scene.transform.Scale;
import javafx.stage.Window;

/**
 * Impresión de tickets y cortes con la impresora del sistema (CUPS en Linux).
 * Las impresoras térmicas de 58 y 80 mm funcionan si tienen su controlador instalado.
 */
final class Printing {

    private Printing() {
    }

    /** Muestra el diálogo de impresión y manda el texto. Devuelve true si se imprimió. */
    static boolean print(String text, Window owner) {
        PrinterJob job = PrinterJob.createPrinterJob();
        if (job == null) {
            Dialogs.error("No hay ninguna impresora configurada en el sistema.\n"
                    + "Agrégala en Configuración → Impresoras.");
            return false;
        }
        if (!job.showPrintDialog(owner)) {
            job.cancelJob();
            return false;
        }
        Node page = layout(text, job.getJobSettings().getPageLayout());
        boolean printed = job.printPage(page);
        if (printed) {
            job.endJob();
        } else {
            job.cancelJob();
            Dialogs.error("No se pudo imprimir. Revisa que la impresora esté encendida y tenga papel.");
        }
        return printed;
    }

    /** Texto monoespaciado, reducido si hace falta para que quepa en el ancho imprimible del papel. */
    private static Node layout(String text, PageLayout pageLayout) {
        Text content = new Text(text);
        content.setFont(Font.font("Monospaced", 8));
        VBox box = new VBox(content);
        new Scene(box); // calcula el tamaño real antes de imprimir
        box.applyCss();
        box.layout();
        double width = content.getLayoutBounds().getWidth();
        double printable = pageLayout.getPrintableWidth();
        if (width > printable && width > 0) {
            double factor = printable / width;
            box.getTransforms().add(new Scale(factor, factor));
        }
        return box;
    }

    /** Área de texto de solo lectura para mostrar un ticket o corte en pantalla. */
    static TextArea preview(String text) {
        TextArea area = new TextArea(text);
        area.setEditable(false);
        area.setStyle("-fx-font-family: 'monospace'; -fx-font-size: 13px;");
        area.setPrefColumnCount(42);
        area.setPrefRowCount(Math.min(30, text.split("\n").length + 1));
        return area;
    }
}
