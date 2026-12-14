package com.iwish.server.db;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;

/** Contributions: adding a chip-in to a wish. */
public class ContributionDAO {

    private static final BigDecimal FIVE_PERCENT = new BigDecimal("0.05");
    private static final BigDecimal MIN_CONTRIBUTION = new BigDecimal("10");

    public static class ContributionResult {
        public final boolean ok;
        public final String code;
        public final Map<String, Object> data = new LinkedHashMap<>();
        public final BigDecimal collected;
        public final int percent;
        public final String status;

        private ContributionResult(boolean ok, String code, BigDecimal collected, int percent, String status) {
            this.ok = ok;
            this.code = code;
            this.collected = collected;
            this.percent = percent;
            this.status = status;
        }

        public static ContributionResult success(BigDecimal collected, int percent, String status) {
            return new ContributionResult(true, null, collected, percent, status);
        }

        public static ContributionResult error(String code) {
            return new ContributionResult(false, code, null, 0, null);
        }

        public ContributionResult with(String key, Object value) {
            data.put(key, value);
            return this;
        }
    }

    public ContributionResult add(int wishId, int contributorId, BigDecimal amount) throws SQLException {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            return ContributionResult.error("INVALID_DATA");
        }

        try (Connection con = Db.connect()) {
            con.setAutoCommit(false);
            try {
                BigDecimal price;
                BigDecimal collected;
                String status;

                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT price, collected_amount, status FROM wish_items WHERE id = ? FOR UPDATE")) {
                    ps.setInt(1, wishId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            con.rollback();
                            return ContributionResult.error("WISH_NOT_FOUND");
                        }
                        price = rs.getBigDecimal("price");
                        collected = rs.getBigDecimal("collected_amount");
                        status = rs.getString("status");
                    }
                }

                if ("FUNDED".equals(status)) {
                    con.rollback();
                    return ContributionResult.error("ITEM_COMPLETE");
                }

                BigDecimal missing = price.subtract(collected);

                BigDecimal min = missing.min(price.multiply(FIVE_PERCENT).max(MIN_CONTRIBUTION));

                if (amount.compareTo(min) < 0) {
                    con.rollback();
                    return ContributionResult.error("AMOUNT_TOO_SMALL").with("min", min);
                }
                if (amount.compareTo(missing) > 0) {
                    con.rollback();
                    return ContributionResult.error("AMOUNT_TOO_BIG").with("max", missing);
                }

                try (PreparedStatement ps = con.prepareStatement(
                        "INSERT INTO contributions (wish_item_id, contributor_id, amount) VALUES (?, ?, ?)")) {
                    ps.setInt(1, wishId);
                    ps.setInt(2, contributorId);
                    ps.setBigDecimal(3, amount);
                    ps.executeUpdate();
                }

                int updated;
                try (PreparedStatement ps = con.prepareStatement(
                        "UPDATE wish_items SET collected_amount = collected_amount + ? "
                        + "WHERE id = ? AND collected_amount + ? <= price")) {
                    ps.setBigDecimal(1, amount);
                    ps.setInt(2, wishId);
                    ps.setBigDecimal(3, amount);
                    updated = ps.executeUpdate();
                }

                if (updated != 1) {
                    // Someone else chipped in first: answer with what is left now
                    con.rollback();
                    try (PreparedStatement ps = con.prepareStatement(
                            "SELECT price - collected_amount, status FROM wish_items WHERE id = ?")) {
                        ps.setInt(1, wishId);
                        try (ResultSet rs = ps.executeQuery()) {
                            rs.next();
                            if ("FUNDED".equals(rs.getString(2))) {
                                return ContributionResult.error("ITEM_COMPLETE");
                            }
                            return ContributionResult.error("AMOUNT_TOO_BIG").with("max", rs.getBigDecimal(1));
                        }
                    }
                }

                BigDecimal newCollected;
                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT collected_amount FROM wish_items WHERE id = ?")) {
                    ps.setInt(1, wishId);
                    try (ResultSet rs = ps.executeQuery()) {
                        rs.next();
                        newCollected = rs.getBigDecimal("collected_amount");
                    }
                }

                String newStatus = newCollected.compareTo(price) >= 0 ? "FUNDED" : "COLLECTING";

                if ("FUNDED".equals(newStatus)) {
                    try (PreparedStatement ps = con.prepareStatement(
                            "UPDATE wish_items SET status = 'FUNDED', completed_at = CURRENT_TIMESTAMP WHERE id = ?")) {
                        ps.setInt(1, wishId);
                        ps.executeUpdate();
                    }
                } else {
                    try (PreparedStatement ps = con.prepareStatement(
                            "UPDATE wish_items SET status = 'COLLECTING' WHERE id = ?")) {
                        ps.setInt(1, wishId);
                        ps.executeUpdate();
                    }
                }

                con.commit();

                int percent = newCollected.multiply(BigDecimal.valueOf(100))
                        .divide(price, 0, RoundingMode.DOWN).intValue();
                return ContributionResult.success(newCollected, percent, newStatus);

            } catch (SQLException e) {
                con.rollback();
                throw e;
            } finally {
                con.setAutoCommit(true);
            }
        }
    }
}
