package com.farmaciamaya.service;

import com.farmaciamaya.db.Database;
import com.farmaciamaya.model.Reports.CashCount;
import com.farmaciamaya.model.Reports.CashierSales;
import com.farmaciamaya.model.Reports.DaySales;
import com.farmaciamaya.model.Reports.ProductSales;
import com.farmaciamaya.model.Reports.Summary;
import com.farmaciamaya.model.User;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * Reportes de ventas. Los rangos de fechas son inclusivos en ambos extremos.
 * Las fechas de las ventas se guardan como texto ISO, así que se comparan como texto.
 */
public final class ReportService {

    private final Database db;
    private final Clock clock;

    public ReportService(Database db) {
        this(db, Clock.systemDefaultZone());
    }

    public ReportService(Database db, Clock clock) {
        this.db = db;
        this.clock = clock;
    }

    public LocalDate today() {
        return LocalDate.now(clock);
    }

    public Summary summary(LocalDate from, LocalDate to) {
        return summary(from, to, null);
    }

    /** Totales del periodo; si {@code userId} no es null, solo de ese cajero. */
    public Summary summary(LocalDate from, LocalDate to, Long userId) {
        checkRange(from, to);
        String sql = "SELECT COUNT(*), COALESCE(SUM(subtotal_cents), 0), COALESCE(SUM(tax_cents), 0),"
                + " COALESCE(SUM(total_cents), 0) FROM sales WHERE created_at >= ? AND created_at < ?"
                + (userId == null ? "" : " AND user_id = ?");
        return db.query(c -> {
            try (PreparedStatement ps = c.prepareStatement(sql)) {
                bindRange(ps, from, to);
                if (userId != null) {
                    ps.setLong(3, userId);
                }
                try (ResultSet rs = ps.executeQuery()) {
                    return new Summary(rs.getInt(1), rs.getLong(2), rs.getLong(3), rs.getLong(4));
                }
            }
        });
    }

    public List<DaySales> byDay(LocalDate from, LocalDate to) {
        checkRange(from, to);
        return db.query(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT substr(created_at, 1, 10) AS day, COUNT(*), SUM(total_cents) FROM sales"
                            + " WHERE created_at >= ? AND created_at < ? GROUP BY day ORDER BY day")) {
                bindRange(ps, from, to);
                try (ResultSet rs = ps.executeQuery()) {
                    List<DaySales> result = new ArrayList<>();
                    while (rs.next()) {
                        result.add(new DaySales(LocalDate.parse(rs.getString(1)), rs.getInt(2), rs.getLong(3)));
                    }
                    return result;
                }
            }
        });
    }

    public List<ProductSales> topProducts(LocalDate from, LocalDate to, int limit) {
        return productSales(from, to, null, limit);
    }

    public List<CashierSales> byCashier(LocalDate from, LocalDate to) {
        checkRange(from, to);
        return db.query(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT u.full_name, COUNT(*), SUM(s.total_cents) FROM sales s JOIN users u ON u.id = s.user_id"
                            + " WHERE s.created_at >= ? AND s.created_at < ?"
                            + " GROUP BY u.id ORDER BY SUM(s.total_cents) DESC")) {
                bindRange(ps, from, to);
                try (ResultSet rs = ps.executeQuery()) {
                    List<CashierSales> result = new ArrayList<>();
                    while (rs.next()) {
                        result.add(new CashierSales(rs.getString(1), rs.getInt(2), rs.getLong(3)));
                    }
                    return result;
                }
            }
        });
    }

    /** Corte de caja del cajero para el día indicado. */
    public CashCount cashCount(User cashier, LocalDate day) {
        Summary summary = summary(day, day, cashier.id());
        LocalDateTime[] range = db.query(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT MIN(created_at), MAX(created_at) FROM sales"
                            + " WHERE created_at >= ? AND created_at < ? AND user_id = ?")) {
                bindRange(ps, day, day);
                ps.setLong(3, cashier.id());
                try (ResultSet rs = ps.executeQuery()) {
                    String first = rs.getString(1);
                    String last = rs.getString(2);
                    return first == null ? new LocalDateTime[2]
                            : new LocalDateTime[]{LocalDateTime.parse(first), LocalDateTime.parse(last)};
                }
            }
        });
        List<ProductSales> products = productSales(day, day, cashier.id(), Integer.MAX_VALUE);
        return new CashCount(day, cashier.fullName(), LocalDateTime.now(clock).truncatedTo(ChronoUnit.MINUTES),
                summary, range[0], range[1], products);
    }

    private List<ProductSales> productSales(LocalDate from, LocalDate to, Long userId, int limit) {
        checkRange(from, to);
        String sql = "SELECT p.name || CASE WHEN p.presentation IS NULL THEN '' ELSE ' (' || p.presentation || ')' END,"
                + " SUM(i.quantity), SUM(i.line_total_cents)"
                + " FROM sale_items i JOIN sales s ON s.id = i.sale_id JOIN products p ON p.id = i.product_id"
                + " WHERE s.created_at >= ? AND s.created_at < ?"
                + (userId == null ? "" : " AND s.user_id = ?")
                + " GROUP BY p.id ORDER BY SUM(i.quantity) DESC, SUM(i.line_total_cents) DESC LIMIT ?";
        return db.query(c -> {
            try (PreparedStatement ps = c.prepareStatement(sql)) {
                bindRange(ps, from, to);
                int next = 3;
                if (userId != null) {
                    ps.setLong(next++, userId);
                }
                ps.setInt(next, limit);
                try (ResultSet rs = ps.executeQuery()) {
                    List<ProductSales> result = new ArrayList<>();
                    while (rs.next()) {
                        result.add(new ProductSales(rs.getString(1), rs.getInt(2), rs.getLong(3)));
                    }
                    return result;
                }
            }
        });
    }

    private static void checkRange(LocalDate from, LocalDate to) {
        if (from == null || to == null) {
            throw new AppException("Indica las fechas del reporte.");
        }
        if (to.isBefore(from)) {
            throw new AppException("La fecha final no puede ser anterior a la inicial.");
        }
    }

    private static void bindRange(PreparedStatement ps, LocalDate from, LocalDate to) throws SQLException {
        ps.setString(1, from.toString());
        ps.setString(2, to.plusDays(1).toString());
    }
}
