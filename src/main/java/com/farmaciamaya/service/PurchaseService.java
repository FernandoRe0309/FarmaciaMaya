package com.farmaciamaya.service;

import com.farmaciamaya.db.DataAccessException;
import com.farmaciamaya.db.Database;
import com.farmaciamaya.model.Money;
import com.farmaciamaya.model.Purchases.LineInput;
import com.farmaciamaya.model.Purchases.Profit;
import com.farmaciamaya.model.Purchases.PurchaseDetail;
import com.farmaciamaya.model.Purchases.PurchaseLine;
import com.farmaciamaya.model.Purchases.PurchaseRow;
import com.farmaciamaya.model.Purchases.Supplier;
import com.farmaciamaya.model.User;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Proveedores, entradas de mercancía y utilidad. Cada renglón de una entrada crea un lote con su costo
 * por pieza sin IVA; como cada venta guarda su lote, la utilidad usa el costo real de lo vendido.
 */
public final class PurchaseService {

    private static final String PURCHASE_ROW_SQL =
            "SELECT pu.id, pu.received_at, s.name, pu.invoice_number,"
                    + " (SELECT COUNT(*) FROM lots l WHERE l.purchase_id = pu.id),"
                    + " (SELECT COALESCE(SUM(l.received_quantity), 0) FROM lots l WHERE l.purchase_id = pu.id),"
                    + " pu.total_cost_cents, u.full_name"
                    + " FROM purchases pu JOIN suppliers s ON s.id = pu.supplier_id JOIN users u ON u.id = pu.user_id";

    private final Database db;
    private final Clock clock;

    public PurchaseService(Database db) {
        this(db, Clock.systemDefaultZone());
    }

    public PurchaseService(Database db, Clock clock) {
        this.db = db;
        this.clock = clock;
    }

    public LocalDate today() {
        return LocalDate.now(clock);
    }

    // ---------- Proveedores ----------

    public List<Supplier> listSuppliers(boolean includeInactive) {
        return db.query(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT id, name, rfc, phone, email, contact, active FROM suppliers"
                            + (includeInactive ? "" : " WHERE active = 1") + " ORDER BY name COLLATE NOCASE");
                 ResultSet rs = ps.executeQuery()) {
                List<Supplier> result = new ArrayList<>();
                while (rs.next()) {
                    result.add(new Supplier(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4),
                            rs.getString(5), rs.getString(6), rs.getBoolean(7)));
                }
                return result;
            }
        });
    }

    /** Crea el proveedor si su id es 0; si no, lo actualiza. */
    public Supplier saveSupplier(Supplier supplier) {
        String name = trim(supplier.name());
        if (name == null) {
            throw new AppException("Escribe el nombre del proveedor.");
        }
        String rfc = trim(supplier.rfc());
        if (rfc != null) {
            rfc = rfc.toUpperCase();
            if (!rfc.matches("[A-ZÑ&]{3,4}\\d{6}[A-Z0-9]{3}")) {
                throw new AppException("El RFC no tiene un formato válido (12 o 13 caracteres).");
            }
        }
        String email = trim(supplier.email());
        if (email != null && !email.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) {
            throw new AppException("El correo no tiene un formato válido.");
        }
        Supplier clean = new Supplier(supplier.id(), name, rfc, trim(supplier.phone()), email,
                trim(supplier.contact()), supplier.id() == 0 || supplier.active());
        try {
            return db.inTransaction(c -> {
                if (clean.id() == 0) {
                    try (PreparedStatement ps = c.prepareStatement(
                            "INSERT INTO suppliers (name, rfc, phone, email, contact) VALUES (?, ?, ?, ?, ?)",
                            Statement.RETURN_GENERATED_KEYS)) {
                        bindSupplier(ps, clean);
                        ps.executeUpdate();
                        long id = Database.generatedId(ps);
                        return new Supplier(id, clean.name(), clean.rfc(), clean.phone(), clean.email(),
                                clean.contact(), true);
                    }
                }
                try (PreparedStatement ps = c.prepareStatement(
                        "UPDATE suppliers SET name = ?, rfc = ?, phone = ?, email = ?, contact = ? WHERE id = ?")) {
                    bindSupplier(ps, clean);
                    ps.setLong(6, clean.id());
                    ps.executeUpdate();
                    return clean;
                }
            });
        } catch (DataAccessException e) {
            if (e.isUniqueViolation()) {
                throw new AppException("Ya existe un proveedor llamado \"" + name + "\".");
            }
            throw e;
        }
    }

    public void setSupplierActive(long supplierId, boolean active) {
        db.inTransaction(c -> {
            try (PreparedStatement ps = c.prepareStatement("UPDATE suppliers SET active = ? WHERE id = ?")) {
                ps.setBoolean(1, active);
                ps.setLong(2, supplierId);
                ps.executeUpdate();
            }
            return null;
        });
    }

    // ---------- Entradas de mercancía ----------

    /** Registra la entrada completa (todos los lotes) o nada. Devuelve el id de la entrada. */
    public long registerPurchase(long supplierId, String invoiceNumber, List<LineInput> lines, User user) {
        if (lines == null || lines.isEmpty()) {
            throw new AppException("Agrega al menos un producto a la entrada.");
        }
        LocalDate today = today();
        for (LineInput line : lines) {
            String product = line.product() == null ? "?" : line.product().displayName();
            if (line.product() == null) {
                throw new AppException("Falta el producto en uno de los renglones.");
            }
            if (trim(line.lotNumber()) == null) {
                throw new AppException("Falta el número de lote de " + product + ".");
            }
            if (line.expiryDate() == null) {
                throw new AppException("Falta la caducidad de " + product + ".");
            }
            if (line.expiryDate().isBefore(today)) {
                throw new AppException("La caducidad de " + product + " ya pasó.");
            }
            if (line.quantity() <= 0) {
                throw new AppException("La cantidad de " + product + " debe ser mayor que cero.");
            }
            if (line.unitCostCents() < 0) {
                throw new AppException("El costo de " + product + " no puede ser negativo.");
            }
        }
        String invoice = trim(invoiceNumber);
        long total = lines.stream().mapToLong(LineInput::totalCents).sum();
        LocalDateTime now = LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
        try {
            return db.inTransaction(c -> {
                try (PreparedStatement ps = c.prepareStatement("SELECT active FROM suppliers WHERE id = ?")) {
                    ps.setLong(1, supplierId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next() || !rs.getBoolean(1)) {
                            throw new AppException("Elige un proveedor activo.");
                        }
                    }
                }
                long purchaseId;
                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO purchases (supplier_id, invoice_number, received_at, user_id, total_cost_cents)"
                                + " VALUES (?, ?, ?, ?, ?)", Statement.RETURN_GENERATED_KEYS)) {
                    ps.setLong(1, supplierId);
                    ps.setString(2, invoice);
                    ps.setString(3, now.toString());
                    ps.setLong(4, user.id());
                    ps.setLong(5, total);
                    ps.executeUpdate();
                    purchaseId = Database.generatedId(ps);
                }
                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO lots (product_id, lot_number, expiry_date, quantity, received_quantity,"
                                + " unit_cost_cents, purchase_id) VALUES (?, ?, ?, ?, ?, ?, ?)")) {
                    for (LineInput line : lines) {
                        ps.setLong(1, line.product().id());
                        ps.setString(2, line.lotNumber().trim());
                        ps.setString(3, line.expiryDate().toString());
                        ps.setInt(4, line.quantity());
                        ps.setInt(5, line.quantity());
                        ps.setLong(6, line.unitCostCents());
                        ps.setLong(7, purchaseId);
                        ps.executeUpdate();
                    }
                }
                return purchaseId;
            });
        } catch (DataAccessException e) {
            if (e.isUniqueViolation()) {
                throw new AppException("La factura " + invoice + " de este proveedor ya se registró.");
            }
            throw e;
        }
    }

    /** Entradas del periodo, de la más reciente a la más antigua. */
    public List<PurchaseRow> listPurchases(LocalDate from, LocalDate to) {
        if (from == null || to == null || to.isBefore(from)) {
            throw new AppException("Revisa las fechas.");
        }
        return db.query(c -> {
            try (PreparedStatement ps = c.prepareStatement(PURCHASE_ROW_SQL
                    + " WHERE pu.received_at >= ? AND pu.received_at < ? ORDER BY pu.id DESC")) {
                ps.setString(1, from.toString());
                ps.setString(2, to.plusDays(1).toString());
                try (ResultSet rs = ps.executeQuery()) {
                    List<PurchaseRow> rows = new ArrayList<>();
                    while (rs.next()) {
                        rows.add(mapRow(rs));
                    }
                    return rows;
                }
            }
        });
    }

    public Optional<PurchaseDetail> purchaseDetail(long purchaseId) {
        return db.query(c -> {
            PurchaseRow header;
            try (PreparedStatement ps = c.prepareStatement(PURCHASE_ROW_SQL + " WHERE pu.id = ?")) {
                ps.setLong(1, purchaseId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        return Optional.empty();
                    }
                    header = mapRow(rs);
                }
            }
            List<PurchaseLine> lines = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT p.name || CASE WHEN p.presentation IS NULL THEN '' ELSE ' (' || p.presentation || ')' END,"
                            + " l.lot_number, l.expiry_date, l.received_quantity, l.unit_cost_cents"
                            + " FROM lots l JOIN products p ON p.id = l.product_id WHERE l.purchase_id = ? ORDER BY l.id")) {
                ps.setLong(1, purchaseId);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        lines.add(new PurchaseLine(rs.getString(1), rs.getString(2),
                                LocalDate.parse(rs.getString(3)), rs.getInt(4), rs.getLong(5)));
                    }
                }
            }
            return Optional.of(new PurchaseDetail(header, lines));
        });
    }

    // ---------- Utilidad ----------

    /**
     * Utilidad bruta de lo vendido en el periodo (por fecha de venta), descontando devoluciones.
     * La venta se toma sin IVA y el costo es el del lote del que salió cada pieza.
     */
    public Profit profit(LocalDate from, LocalDate to) {
        if (from == null || to == null || to.isBefore(from)) {
            throw new AppException("Revisa las fechas.");
        }
        return db.query(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT i.quantity - COALESCE((SELECT SUM(ri.quantity) FROM return_items ri"
                            + " WHERE ri.sale_item_id = i.id), 0), i.unit_price_cents, i.tax_rate, l.unit_cost_cents"
                            + " FROM sale_items i JOIN sales s ON s.id = i.sale_id JOIN lots l ON l.id = i.lot_id"
                            + " WHERE s.created_at >= ? AND s.created_at < ?")) {
                ps.setString(1, from.toString());
                ps.setString(2, to.plusDays(1).toString());
                long revenue = 0;
                long cost = 0;
                int withoutCost = 0;
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        int qty = rs.getInt(1);
                        if (qty <= 0) {
                            continue;
                        }
                        long unitCost = rs.getLong(4);
                        if (rs.wasNull()) {
                            withoutCost += qty;
                            continue;
                        }
                        long gross = qty * rs.getLong(2);
                        revenue += gross - Money.taxIncluded(gross, rs.getInt(3));
                        cost += qty * unitCost;
                    }
                }
                return new Profit(revenue, cost, withoutCost);
            }
        });
    }

    private static PurchaseRow mapRow(ResultSet rs) throws SQLException {
        return new PurchaseRow(rs.getLong(1), LocalDateTime.parse(rs.getString(2)), rs.getString(3),
                rs.getString(4), rs.getInt(5), rs.getInt(6), rs.getLong(7), rs.getString(8));
    }

    private static void bindSupplier(PreparedStatement ps, Supplier s) throws SQLException {
        ps.setString(1, s.name());
        ps.setString(2, s.rfc());
        ps.setString(3, s.phone());
        ps.setString(4, s.email());
        ps.setString(5, s.contact());
    }

    private static String trim(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
