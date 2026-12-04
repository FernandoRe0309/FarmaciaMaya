-- Formas de pago: efectivo, tarjeta y transferencia, con pagos mixtos

CREATE TABLE sale_payments (
    id           INTEGER PRIMARY KEY,
    sale_id      INTEGER NOT NULL REFERENCES sales (id),
    method       TEXT    NOT NULL CHECK (method IN ('EFECTIVO', 'TARJETA', 'TRANSFERENCIA')),
    amount_cents INTEGER NOT NULL CHECK (amount_cents > 0),
    reference    TEXT
);

CREATE INDEX idx_sale_payments_sale ON sale_payments (sale_id);

-- Hasta esta versión todas las ventas se cobraban en efectivo
INSERT INTO sale_payments (sale_id, method, amount_cents)
SELECT id, 'EFECTIVO', total_cents FROM sales WHERE total_cents > 0;

ALTER TABLE returns ADD COLUMN refund_method TEXT NOT NULL DEFAULT 'EFECTIVO'
    CHECK (refund_method IN ('EFECTIVO', 'TARJETA', 'TRANSFERENCIA'));
