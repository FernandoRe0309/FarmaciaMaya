package com.farmaciamaya.service;

import com.farmaciamaya.db.Database;
import com.farmaciamaya.model.Cart;
import com.farmaciamaya.model.SaleReceipt;
import com.farmaciamaya.model.User;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/** Registro de ventas. */
public final class SalesService {

    private final Database db;
    private final Clock clock;

    public SalesService(Database db) {
        this(db, Clock.systemDefaultZone());
    }

    public SalesService(Database db, Clock clock) {
        this.db = db;
        this.clock = clock;
    }

    /**
     * Registra la venta y descuenta las existencias, tomando primero de los lotes que caducan antes (FEFO).
     * Los lotes caducados nunca se venden. Si falta existencia de algún producto no se guarda nada.
     */
    public SaleReceipt checkout(Cart cart, long paidCents, User cashier) {
        if (cart.isEmpty()) {
            throw new AppException("La venta no tiene productos.");
        }
        long total = cart.totalCents();
        if (paidCents < total) {
            throw new AppException("El pago es menor que el total.");
        }
        long tax = cart.taxCents();
        long subtotal = total - tax;
        long change = paidCents - total;
        LocalDateTime now = LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
        String today = now.toLocalDate().toString();

        long saleId = db.inTransaction(c -> {
            long id;
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO sales (user_id, created_at, subtotal_cents, tax_cents, total_cents,"
                            + " paid_cents, change_cents) VALUES (?, ?, ?, ?, ?, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS)) {
                ps.setLong(1, cashier.id());
                ps.setString(2, now.toString());
                ps.setLong(3, subtotal);
                ps.setLong(4, tax);
                ps.setLong(5, total);
                ps.setLong(6, paidCents);
                ps.setLong(7, change);
                ps.executeUpdate();
                id = Database.generatedId(ps);
            }
            for (Cart.Line line : cart.lines()) {
                consumeLots(c, id, line, today);
            }
            return id;
        });

        List<SaleReceipt.Line> receiptLines = new ArrayList<>();
        for (Cart.Line line : cart.lines()) {
            receiptLines.add(new SaleReceipt.Line(line.product().displayName(), line.quantity(),
                    line.product().priceCents(), line.totalCents()));
        }
        return new SaleReceipt(saleId, now, cashier.fullName(), receiptLines,
                subtotal, tax, total, paidCents, change);
    }

    private static void consumeLots(Connection c, long saleId, Cart.Line line, String today) throws SQLException {
        long productId = line.product().id();
        int remaining = line.quantity();
        record Available(long lotId, int quantity) {
        }
        List<Available> lots = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT id, quantity FROM lots WHERE product_id = ? AND quantity > 0 AND expiry_date >= ?"
                        + " ORDER BY expiry_date, id")) {
            ps.setLong(1, productId);
            ps.setString(2, today);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    lots.add(new Available(rs.getLong(1), rs.getInt(2)));
                }
            }
        }
        int available = lots.stream().mapToInt(Available::quantity).sum();
        if (available < remaining) {
            throw new AppException("No hay existencia suficiente de " + line.product().displayName()
                    + ". Disponibles: " + available + ".");
        }
        try (PreparedStatement update = c.prepareStatement("UPDATE lots SET quantity = quantity - ? WHERE id = ?");
             PreparedStatement insert = c.prepareStatement(
                     "INSERT INTO sale_items (sale_id, product_id, lot_id, quantity, unit_price_cents, tax_rate,"
                             + " line_total_cents) VALUES (?, ?, ?, ?, ?, ?, ?)")) {
            for (Available lot : lots) {
                if (remaining == 0) {
                    break;
                }
                int take = Math.min(remaining, lot.quantity());
                update.setInt(1, take);
                update.setLong(2, lot.lotId());
                update.executeUpdate();

                insert.setLong(1, saleId);
                insert.setLong(2, productId);
                insert.setLong(3, lot.lotId());
                insert.setInt(4, take);
                insert.setLong(5, line.product().priceCents());
                insert.setInt(6, line.product().taxRate());
                insert.setLong(7, take * line.product().priceCents());
                insert.executeUpdate();
                remaining -= take;
            }
        }
    }
}
