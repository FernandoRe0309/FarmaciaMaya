package com.farmaciamaya.model;

/**
 * Producto del catálogo. El precio incluye IVA.
 * Un id de 0 indica un producto que todavía no se ha guardado.
 */
public record Product(
        long id,
        String barcode,
        String name,
        String activeIngredient,
        String presentation,
        long priceCents,
        int taxRate,
        int minStock,
        boolean requiresPrescription) {

    public Product withId(long newId) {
        return new Product(newId, barcode, name, activeIngredient, presentation,
                priceCents, taxRate, minStock, requiresPrescription);
    }

    /** Nombre con presentación, por ejemplo "Paracetamol (500 mg, 20 tabletas)". */
    public String displayName() {
        return presentation == null || presentation.isBlank() ? name : name + " (" + presentation + ")";
    }

    /** Se muestra así en listas de selección. */
    @Override
    public String toString() {
        return displayName();
    }
}
