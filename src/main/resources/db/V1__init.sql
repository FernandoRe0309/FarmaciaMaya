-- Esquema inicial de Farmacia Maya
-- Importes en centavos (enteros) para evitar errores de redondeo
-- Fechas en formato ISO (yyyy-MM-dd y yyyy-MM-ddTHH:mm:ss)

CREATE TABLE users (
    id            INTEGER PRIMARY KEY,
    username      TEXT    NOT NULL UNIQUE COLLATE NOCASE,
    full_name     TEXT    NOT NULL,
    password_hash TEXT    NOT NULL,
    role          TEXT    NOT NULL CHECK (role IN ('ADMIN', 'CAJERO')),
    active        INTEGER NOT NULL DEFAULT 1,
    created_at    TEXT    NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE products (
    id                    INTEGER PRIMARY KEY,
    barcode               TEXT UNIQUE,
    name                  TEXT    NOT NULL,
    active_ingredient     TEXT,
    presentation          TEXT,
    price_cents           INTEGER NOT NULL CHECK (price_cents >= 0),
    tax_rate              INTEGER NOT NULL DEFAULT 0 CHECK (tax_rate IN (0, 16)),
    min_stock             INTEGER NOT NULL DEFAULT 0 CHECK (min_stock >= 0),
    requires_prescription INTEGER NOT NULL DEFAULT 0,
    active                INTEGER NOT NULL DEFAULT 1
);

CREATE INDEX idx_products_name ON products (name);

CREATE TABLE lots (
    id          INTEGER PRIMARY KEY,
    product_id  INTEGER NOT NULL REFERENCES products (id),
    lot_number  TEXT    NOT NULL,
    expiry_date TEXT    NOT NULL,
    quantity    INTEGER NOT NULL CHECK (quantity >= 0),
    received_at TEXT    NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_lots_product_expiry ON lots (product_id, expiry_date);

CREATE TABLE sales (
    id             INTEGER PRIMARY KEY,
    user_id        INTEGER NOT NULL REFERENCES users (id),
    created_at     TEXT    NOT NULL,
    subtotal_cents INTEGER NOT NULL,
    tax_cents      INTEGER NOT NULL,
    total_cents    INTEGER NOT NULL,
    paid_cents     INTEGER NOT NULL,
    change_cents   INTEGER NOT NULL
);

CREATE INDEX idx_sales_created_at ON sales (created_at);

CREATE TABLE sale_items (
    id               INTEGER PRIMARY KEY,
    sale_id          INTEGER NOT NULL REFERENCES sales (id),
    product_id       INTEGER NOT NULL REFERENCES products (id),
    lot_id           INTEGER NOT NULL REFERENCES lots (id),
    quantity         INTEGER NOT NULL CHECK (quantity > 0),
    unit_price_cents INTEGER NOT NULL,
    tax_rate         INTEGER NOT NULL,
    line_total_cents INTEGER NOT NULL
);

CREATE INDEX idx_sale_items_sale ON sale_items (sale_id);
CREATE INDEX idx_sale_items_lot ON sale_items (lot_id);
