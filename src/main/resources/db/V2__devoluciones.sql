-- Devoluciones (y cancelaciones, que son devoluciones de toda la venta)

CREATE TABLE returns (
    id               INTEGER PRIMARY KEY,
    sale_id          INTEGER NOT NULL REFERENCES sales (id),
    user_id          INTEGER NOT NULL REFERENCES users (id),
    authorized_by    INTEGER NOT NULL REFERENCES users (id),
    created_at       TEXT    NOT NULL,
    reason           TEXT    NOT NULL,
    restocked        INTEGER NOT NULL,
    total_cents      INTEGER NOT NULL,
    tax_cents        INTEGER NOT NULL
);

CREATE INDEX idx_returns_sale ON returns (sale_id);
CREATE INDEX idx_returns_created_at ON returns (created_at);

CREATE TABLE return_items (
    id               INTEGER PRIMARY KEY,
    return_id        INTEGER NOT NULL REFERENCES returns (id),
    sale_item_id     INTEGER NOT NULL REFERENCES sale_items (id),
    quantity         INTEGER NOT NULL CHECK (quantity > 0),
    line_total_cents INTEGER NOT NULL
);

CREATE INDEX idx_return_items_sale_item ON return_items (sale_item_id);
