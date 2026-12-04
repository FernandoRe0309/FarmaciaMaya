-- Proveedores y entradas de mercancía con costo

CREATE TABLE suppliers (
    id       INTEGER PRIMARY KEY,
    name     TEXT    NOT NULL UNIQUE COLLATE NOCASE,
    rfc      TEXT,
    phone    TEXT,
    email    TEXT,
    contact  TEXT,
    active   INTEGER NOT NULL DEFAULT 1
);

CREATE TABLE purchases (
    id               INTEGER PRIMARY KEY,
    supplier_id      INTEGER NOT NULL REFERENCES suppliers (id),
    invoice_number   TEXT,
    received_at      TEXT    NOT NULL,
    user_id          INTEGER NOT NULL REFERENCES users (id),
    total_cost_cents INTEGER NOT NULL
);

CREATE INDEX idx_purchases_received_at ON purchases (received_at);

-- La misma factura de un proveedor no se puede registrar dos veces
CREATE UNIQUE INDEX idx_purchases_invoice ON purchases (supplier_id, invoice_number COLLATE NOCASE)
    WHERE invoice_number IS NOT NULL;

-- Costo por pieza sin IVA. NULL en los lotes registrados antes de esta versión (costo desconocido)
ALTER TABLE lots ADD COLUMN unit_cost_cents INTEGER CHECK (unit_cost_cents IS NULL OR unit_cost_cents >= 0);
ALTER TABLE lots ADD COLUMN purchase_id INTEGER REFERENCES purchases (id);
ALTER TABLE lots ADD COLUMN received_quantity INTEGER;

UPDATE lots SET received_quantity = quantity;

CREATE INDEX idx_lots_purchase ON lots (purchase_id);
