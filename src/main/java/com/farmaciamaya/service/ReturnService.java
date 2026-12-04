package com.farmaciamaya.service;

import com.farmaciamaya.db.Database;
import com.farmaciamaya.model.Money;
import com.farmaciamaya.model.Payment;
import com.farmaciamaya.model.PaymentMethod;
import com.farmaciamaya.model.Returns.ReturnLine;
import com.farmaciamaya.model.Returns.ReturnReceipt;
import com.farmaciamaya.model.Returns.SaleDetail;
import com.farmaciamaya.model.Returns.SaleLine;
import com.farmaciamaya.model.Returns.SaleRow;
import com.farmaciamaya.model.User;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Devoluciones parciales o totales (cancelaciones). Reglas:
 * <ul>
 *   <li>No se puede devolver más de lo vendido en cada renglón, contando devoluciones anteriores.</li>
 *   <li>Siempre las autoriza un administrador activo y llevan un motivo.</li>
 *   <li>Si los productos están en buen estado, regresan a su lote original; si no, son merma.</li>
 *   <li>Si el reembolso es en efectivo, sale de la caja de quien registra la devolución y se resta en su
 *       corte. Los reembolsos a tarjeta o por transferencia no afectan el efectivo.</li>
 * </ul>
 */
public final class ReturnService {

    private final Database db;
    private final Clock clock;

    public ReturnService(Database db) {
        this(db, Clock.systemDefaultZone());
    }

    public ReturnService(Database db, Clock clock) {
        this.db = db;
        this.clock = clock;
    }

    public LocalDate today() {
        return LocalDate.now(clock);
    }

    public Optional<SaleDetail> findSale(long saleId) {
        return db.query(c -> loadSale(c, saleId));
    }

    /** Ventas de un día, de la más reciente a la más antigua. */
    public List<SaleRow> salesOf(LocalDate day) {
        return db.query(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT s.id, s.created_at, u.full_name, s.total_cents,"
                            + " COALESCE((SELECT SUM(r.total_cents) FROM returns r WHERE r.sale_id = s.id), 0)"
                            + " FROM sales s JOIN users u ON u.id = s.user_id"
                            + " WHERE s.created_at >= ? AND s.created_at < ? ORDER BY s.id DESC")) {
                ps.setString(1, day.toString());
                ps.setString(2, day.plusDays(1).toString());
                try (ResultSet rs = ps.executeQuery()) {
                    List<SaleRow> rows = new ArrayList<>();
                    while (rs.next()) {
                        rows.add(new SaleRow(rs.getLong(1), LocalDateTime.parse(rs.getString(2)),
                                rs.getString(3), rs.getLong(4), rs.getLong(5)));
                    }
                    return rows;
                }
            }
        });
    }

    /**
     * Registra la devolución.
     *
     * @param quantities piezas a devolver por renglón de venta (saleItemId → cantidad); los ceros se ignoran
     * @param restock      true si los productos están en buen estado y regresan a su lote
     * @param refundMethod cómo se reembolsa; solo el efectivo sale de la caja
     * @param cashier      quien registra la devolución (y entrega el efectivo, si es en efectivo)
     * @param authorizer   administrador que autoriza
     */
    public ReturnReceipt registerReturn(long saleId, Map<Long, Integer> quantities, String reason,
                                        boolean restock, PaymentMethod refundMethod,
                                        User cashier, User authorizer) {
        if (refundMethod == null) {
            throw new AppException("Indica cómo se hace el reembolso.");
        }
        String cleanReason = reason == null ? "" : reason.trim();
        if (cleanReason.isEmpty()) {
            throw new AppException("Escribe el motivo de la devolución.");
        }
        if (authorizer == null || !authorizer.isAdmin() || !authorizer.active()) {
            throw new AppException("La devolución debe autorizarla un administrador.");
        }
        Map<Long, Integer> requested = new LinkedHashMap<>();
        quantities.forEach((itemId, qty) -> {
            if (qty == null || qty < 0) {
                throw new AppException("Las cantidades a devolver no pueden ser negativas.");
            }
            if (qty > 0) {
                requested.put(itemId, qty);
            }
        });
        if (requested.isEmpty()) {
            throw new AppException("Indica qué productos se devuelven.");
        }
        LocalDateTime now = LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);

        return db.inTransaction(c -> {
            SaleDetail sale = loadSale(c, saleId)
                    .orElseThrow(() -> new AppException("No existe el ticket #" + saleId + "."));
            Map<Long, SaleLine> lines = new LinkedHashMap<>();
            sale.lines().forEach(l -> lines.put(l.saleItemId(), l));

            List<ReturnLine> receiptLines = new ArrayList<>();
            long total = 0;
            long tax = 0;
            for (Map.Entry<Long, Integer> entry : requested.entrySet()) {
                SaleLine line = lines.get(entry.getKey());
                if (line == null) {
                    throw new AppException("Uno de los productos no pertenece al ticket #" + saleId + ".");
                }
                int qty = entry.getValue();
                if (qty > line.returnable()) {
                    throw new AppException("De " + line.product() + " solo se pueden devolver "
                            + line.returnable() + " piezas.");
                }
                long amount = qty * line.unitPriceCents();
                total += amount;
                tax += Money.taxIncluded(amount, line.taxRate());
                receiptLines.add(new ReturnLine(line.product(), qty, amount));
            }

            long returnId;
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO returns (sale_id, user_id, authorized_by, created_at, reason, restocked,"
                            + " total_cents, tax_cents, refund_method) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(9, refundMethod.name());
                ps.setLong(1, saleId);
                ps.setLong(2, cashier.id());
                ps.setLong(3, authorizer.id());
                ps.setString(4, now.toString());
                ps.setString(5, cleanReason);
                ps.setBoolean(6, restock);
                ps.setLong(7, total);
                ps.setLong(8, tax);
                ps.executeUpdate();
                returnId = Database.generatedId(ps);
            }
            try (PreparedStatement item = c.prepareStatement(
                    "INSERT INTO return_items (return_id, sale_item_id, quantity, line_total_cents) VALUES (?, ?, ?, ?)");
                 PreparedStatement stock = c.prepareStatement(
                         "UPDATE lots SET quantity = quantity + ?"
                                 + " WHERE id = (SELECT lot_id FROM sale_items WHERE id = ?)")) {
                for (Map.Entry<Long, Integer> entry : requested.entrySet()) {
                    SaleLine line = lines.get(entry.getKey());
                    item.setLong(1, returnId);
                    item.setLong(2, entry.getKey());
                    item.setInt(3, entry.getValue());
                    item.setLong(4, entry.getValue() * line.unitPriceCents());
                    item.executeUpdate();
                    if (restock) {
                        stock.setInt(1, entry.getValue());
                        stock.setLong(2, entry.getKey());
                        stock.executeUpdate();
                    }
                }
            }
            return new ReturnReceipt(returnId, saleId, now, cashier.fullName(), authorizer.fullName(),
                    cleanReason, restock, refundMethod, receiptLines, total, tax);
        });
    }

    private static Optional<SaleDetail> loadSale(Connection c, long saleId) throws SQLException {
        LocalDateTime createdAt;
        String cashier;
        long total;
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT s.created_at, u.full_name, s.total_cents FROM sales s JOIN users u ON u.id = s.user_id"
                        + " WHERE s.id = ?")) {
            ps.setLong(1, saleId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                createdAt = LocalDateTime.parse(rs.getString(1));
                cashier = rs.getString(2);
                total = rs.getLong(3);
            }
        }
        List<SaleLine> lines = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT i.id, p.name || CASE WHEN p.presentation IS NULL THEN '' ELSE ' (' || p.presentation || ')' END,"
                        + " l.lot_number, i.quantity,"
                        + " COALESCE((SELECT SUM(ri.quantity) FROM return_items ri WHERE ri.sale_item_id = i.id), 0),"
                        + " i.unit_price_cents, i.tax_rate"
                        + " FROM sale_items i JOIN products p ON p.id = i.product_id JOIN lots l ON l.id = i.lot_id"
                        + " WHERE i.sale_id = ? ORDER BY i.id")) {
            ps.setLong(1, saleId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    lines.add(new SaleLine(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getInt(4),
                            rs.getInt(5), rs.getLong(6), rs.getInt(7)));
                }
            }
        }
        long returned;
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT COALESCE(SUM(total_cents), 0) FROM returns WHERE sale_id = ?")) {
            ps.setLong(1, saleId);
            try (ResultSet rs = ps.executeQuery()) {
                returned = rs.getLong(1);
            }
        }
        List<Payment> payments = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT method, amount_cents, reference FROM sale_payments WHERE sale_id = ? ORDER BY id")) {
            ps.setLong(1, saleId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    payments.add(new Payment(PaymentMethod.valueOf(rs.getString(1)), rs.getLong(2), rs.getString(3)));
                }
            }
        }
        return Optional.of(new SaleDetail(saleId, createdAt, cashier, total, returned, lines, payments));
    }
}
