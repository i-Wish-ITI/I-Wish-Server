package com.iwish.server.db;

import com.iwish.server.model.DayTotal;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Numbers for the Dashboard. */
public class StatsDao {

    public int countWishItems() throws SQLException {
        return queryInt("SELECT COUNT(*) FROM wish_items");
    }

    /** How many wishes one user owns (the admin Clients table). */
    public int countWishesFor(int userId) throws SQLException {
        String sql = "SELECT COUNT(*) FROM wish_items WHERE owner_id = ?";
        try (Connection con = Db.connect();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    /** Wishes that are fully funded ("gifts completed" on the board card). */
    public int countFundedWishes() throws SQLException {
        return queryInt("SELECT COUNT(*) FROM wish_items WHERE status = 'FUNDED'");
    }

    public BigDecimal sumContributions() throws SQLException {
        return queryDecimal("SELECT SUM(amount) FROM contributions");
    }

    /** Sum of the prices of all wishes: the amount that would have to be collected to fund everything. */
    public BigDecimal sumWishPrices() throws SQLException {
        return queryDecimal("SELECT SUM(price) FROM wish_items");
    }

    /** Contributions per day for the last N days, oldest first, with 0 for quiet days. */
    public List<DayTotal> contributionsPerDay(int days) throws SQLException {
        LocalDate today = LocalDate.now();
        LocalDate first = today.minusDays(days - 1L);
        Map<LocalDate, BigDecimal> totals = new LinkedHashMap<>();
        for (int i = 0; i < days; i++) {
            totals.put(first.plusDays(i), BigDecimal.ZERO);
        }
        String sql = "SELECT created_at, amount FROM contributions WHERE created_at >= ?";
        try (Connection con = Db.connect();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setTimestamp(1, Timestamp.valueOf(first.atStartOfDay()));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    LocalDate day = rs.getTimestamp("created_at").toLocalDateTime().toLocalDate();
                    BigDecimal amount = rs.getBigDecimal("amount");
                    BigDecimal sum = totals.get(day);
                    if (sum != null) {
                        totals.put(day, sum.add(amount));
                    }
                }
            }
        }
        List<DayTotal> result = new ArrayList<>();
        totals.forEach((day, sum) -> result.add(new DayTotal(day, sum)));
        return result;
    }

    private int queryInt(String sql) throws SQLException {
        try (Connection con = Db.connect();
             PreparedStatement ps = con.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getInt(1);
        }
    }

    private BigDecimal queryDecimal(String sql) throws SQLException {
        try (Connection con = Db.connect();
             PreparedStatement ps = con.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            rs.next();
            BigDecimal value = rs.getBigDecimal(1);
            return value == null ? BigDecimal.ZERO : value;
        }
    }
}
