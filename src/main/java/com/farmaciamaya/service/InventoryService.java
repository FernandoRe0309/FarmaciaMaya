package com.farmaciamaya.service;

import com.farmaciamaya.db.DataAccessException;
import com.farmaciamaya.db.Database;
import com.farmaciamaya.model.Lot;
import com.farmaciamaya.model.Product;
import com.farmaciamaya.model.ProductStock;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Catálogo de productos y lotes. Solo cuentan como existencia los lotes sin caducar. */
public final class InventoryService {

    private static final String PRODUCT_COLUMNS =
            "p.id, p.barcode, p.name, p.active_ingredient, p.presentation, p.price_cents, "
                    + "p.tax_rate, p.min_stock, p.requires_prescription";

    private final Database db;
    private final Clock clock;

    public InventoryService(Database db) {
        this(db, Clock.systemDefaultZone());
    }

    public InventoryService(Database db, Clock clock) {
        this.db = db;
        this.clock = clock;
    }

    public LocalDate today() {
        return LocalDate.now(clock);
    }

    /** Productos activos con su existencia; el filtro busca en nombre, sustancia activa o código. */
    public List<ProductStock> listProducts(String filter) {
        String text = filter == null ? "" : filter.trim();
        String today = today().toString();
        String sql = "SELECT " + PRODUCT_COLUMNS + ", "
                + " COALESCE(SUM(CASE WHEN l.expiry_date >= ? THEN l.quantity END), 0) AS stock,"
                + " MIN(CASE WHEN l.expiry_date >= ? AND l.quantity > 0 THEN l.expiry_date END) AS next_expiry,"
                + " COALESCE(SUM(CASE WHEN l.expiry_date < ? THEN l.quantity END), 0) AS expired,"
                + " (SELECT lc.unit_cost_cents FROM lots lc WHERE lc.product_id = p.id AND lc.unit_cost_cents IS NOT NULL"
                + "  ORDER BY lc.received_at DESC, lc.id DESC LIMIT 1) AS last_cost"
                + " FROM products p LEFT JOIN lots l ON l.product_id = p.id"
                + " WHERE p.active = 1 AND (? = '' OR p.name LIKE ? OR p.active_ingredient LIKE ? OR p.barcode = ?)"
                + " GROUP BY p.id ORDER BY p.name COLLATE NOCASE";
        return db.query(c -> {
            try (PreparedStatement ps = c.prepareStatement(sql)) {
                ps.setString(1, today);
                ps.setString(2, today);
                ps.setString(3, today);
                ps.setString(4, text);
                ps.setString(5, "%" + text + "%");
                ps.setString(6, "%" + text + "%");
                ps.setString(7, text);
                try (ResultSet rs = ps.executeQuery()) {
                    List<ProductStock> result = new ArrayList<>();
                    while (rs.next()) {
                        String nextExpiry = rs.getString("next_expiry");
                        long lastCost = rs.getLong("last_cost");
                        Long lastCostOrNull = rs.wasNull() ? null : lastCost;
                        result.add(new ProductStock(
                                mapProduct(rs),
                                rs.getInt("stock"),
                                nextExpiry == null ? null : LocalDate.parse(nextExpiry),
                                rs.getInt("expired"),
                                lastCostOrNull));
                    }
                    return result;
                }
            }
        });
    }

    /** Búsqueda rápida para el punto de venta. */
    public List<Product> search(String text, int limit) {
        String pattern = "%" + (text == null ? "" : text.trim()) + "%";
        return db.query(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT " + PRODUCT_COLUMNS + " FROM products p WHERE p.active = 1"
                            + " AND (p.name LIKE ? OR p.active_ingredient LIKE ? OR p.barcode LIKE ?)"
                            + " ORDER BY p.name COLLATE NOCASE LIMIT ?")) {
                ps.setString(1, pattern);
                ps.setString(2, pattern);
                ps.setString(3, pattern);
                ps.setInt(4, limit);
                try (ResultSet rs = ps.executeQuery()) {
                    List<Product> result = new ArrayList<>();
                    while (rs.next()) {
                        result.add(mapProduct(rs));
                    }
                    return result;
                }
            }
        });
    }

    public Optional<Product> findByBarcode(String barcode) {
        if (barcode == null || barcode.isBlank()) {
            return Optional.empty();
        }
        return db.query(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT " + PRODUCT_COLUMNS + " FROM products p WHERE p.active = 1 AND p.barcode = ?")) {
                ps.setString(1, barcode.trim());
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? Optional.of(mapProduct(rs)) : Optional.empty();
                }
            }
        });
    }

    /** Crea el producto si su id es 0; si no, lo actualiza. */
    public Product saveProduct(Product product) {
        Product clean = validate(product);
        try {
            return db.inTransaction(c -> {
                if (clean.id() == 0) {
                    try (PreparedStatement ps = c.prepareStatement(
                            "INSERT INTO products (barcode, name, active_ingredient, presentation, price_cents,"
                                    + " tax_rate, min_stock, requires_prescription) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                            Statement.RETURN_GENERATED_KEYS)) {
                        bindProduct(ps, clean);
                        ps.executeUpdate();
                        return clean.withId(Database.generatedId(ps));
                    }
                }
                try (PreparedStatement ps = c.prepareStatement(
                        "UPDATE products SET barcode = ?, name = ?, active_ingredient = ?, presentation = ?,"
                                + " price_cents = ?, tax_rate = ?, min_stock = ?, requires_prescription = ?"
                                + " WHERE id = ?")) {
                    bindProduct(ps, clean);
                    ps.setLong(9, clean.id());
                    if (ps.executeUpdate() == 0) {
                        throw new AppException("El producto ya no existe.");
                    }
                    return clean;
                }
            });
        } catch (DataAccessException e) {
            if (e.isUniqueViolation()) {
                throw new AppException("Ya existe un producto con el código de barras " + clean.barcode() + ".");
            }
            throw e;
        }
    }

    /** Oculta el producto del catálogo sin borrar su historial de ventas. */
    public void deactivateProduct(long productId) {
        db.inTransaction(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE products SET active = 0, barcode = NULL WHERE id = ?")) {
                ps.setLong(1, productId);
                ps.executeUpdate();
            }
            return null;
        });
    }

    public Lot receiveLot(long productId, String lotNumber, LocalDate expiryDate, int quantity) {
        String cleanLot = lotNumber == null ? "" : lotNumber.trim();
        if (cleanLot.isEmpty()) {
            throw new AppException("Escribe el número de lote.");
        }
        if (expiryDate == null) {
            throw new AppException("Indica la fecha de caducidad.");
        }
        if (expiryDate.isBefore(today())) {
            throw new AppException("La fecha de caducidad ya pasó.");
        }
        if (quantity <= 0) {
            throw new AppException("La cantidad debe ser mayor que cero.");
        }
        return db.inTransaction(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO lots (product_id, lot_number, expiry_date, quantity, received_quantity)"
                            + " VALUES (?, ?, ?, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS)) {
                ps.setLong(1, productId);
                ps.setString(2, cleanLot);
                ps.setString(3, expiryDate.toString());
                ps.setInt(4, quantity);
                ps.setInt(5, quantity);
                ps.executeUpdate();
                return new Lot(Database.generatedId(ps), productId, cleanLot, expiryDate, quantity);
            }
        });
    }

    /** Lotes con existencias, del que caduca antes al que caduca después. */
    public List<Lot> lotsOf(long productId) {
        return db.query(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT id, product_id, lot_number, expiry_date, quantity FROM lots"
                            + " WHERE product_id = ? AND quantity > 0 ORDER BY expiry_date, id")) {
                ps.setLong(1, productId);
                try (ResultSet rs = ps.executeQuery()) {
                    List<Lot> lots = new ArrayList<>();
                    while (rs.next()) {
                        lots.add(new Lot(rs.getLong("id"), rs.getLong("product_id"), rs.getString("lot_number"),
                                LocalDate.parse(rs.getString("expiry_date")), rs.getInt("quantity")));
                    }
                    return lots;
                }
            }
        });
    }

    /** Unidades vendibles (en lotes sin caducar). */
    public int availableStock(long productId) {
        return db.query(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT COALESCE(SUM(quantity), 0) FROM lots WHERE product_id = ? AND expiry_date >= ?")) {
                ps.setLong(1, productId);
                ps.setString(2, today().toString());
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.getInt(1);
                }
            }
        });
    }

    private static Product validate(Product p) {
        String name = p.name() == null ? "" : p.name().trim();
        if (name.isEmpty()) {
            throw new AppException("Escribe el nombre del producto.");
        }
        if (p.priceCents() < 0) {
            throw new AppException("El precio no puede ser negativo.");
        }
        if (p.taxRate() != 0 && p.taxRate() != 16) {
            throw new AppException("El IVA debe ser 0% o 16%.");
        }
        if (p.minStock() < 0) {
            throw new AppException("La existencia mínima no puede ser negativa.");
        }
        return new Product(p.id(), blankToNull(p.barcode()), name, blankToNull(p.activeIngredient()),
                blankToNull(p.presentation()), p.priceCents(), p.taxRate(), p.minStock(), p.requiresPrescription());
    }

    private static void bindProduct(PreparedStatement ps, Product p) throws SQLException {
        ps.setString(1, p.barcode());
        ps.setString(2, p.name());
        ps.setString(3, p.activeIngredient());
        ps.setString(4, p.presentation());
        ps.setLong(5, p.priceCents());
        ps.setInt(6, p.taxRate());
        ps.setInt(7, p.minStock());
        ps.setBoolean(8, p.requiresPrescription());
    }

    static Product mapProduct(ResultSet rs) throws SQLException {
        return new Product(
                rs.getLong("id"),
                rs.getString("barcode"),
                rs.getString("name"),
                rs.getString("active_ingredient"),
                rs.getString("presentation"),
                rs.getLong("price_cents"),
                rs.getInt("tax_rate"),
                rs.getInt("min_stock"),
                rs.getBoolean("requires_prescription"));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
