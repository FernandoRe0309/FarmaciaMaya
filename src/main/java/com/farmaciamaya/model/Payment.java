package com.farmaciamaya.model;

/**
 * Un pago de una venta. En efectivo, el importe es lo que se aplica a la venta (sin el cambio).
 *
 * @param reference últimos dígitos de la tarjeta, número de autorización o folio de la transferencia (opcional)
 */
public record Payment(PaymentMethod method, long amountCents, String reference) {

    public static Payment cash(long amountCents) {
        return new Payment(PaymentMethod.EFECTIVO, amountCents, null);
    }

    public String describe() {
        return reference == null || reference.isBlank() ? method.label() : method.label() + " (" + reference + ")";
    }
}
