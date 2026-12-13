package com.iwish.server.db;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/** Contributions: adding a chip-in to a wish. */
public class ContributionDAO {

    private static final BigDecimal FIVE_PERCENT = new BigDecimal("0.05");
    private static final BigDecimal MIN_CONTRIBUTION = new BigDecimal("10");

    public static class ContributionResult {
        public final BigDecimal collected;
        public final int percent;
        public final String status;

        public ContributionResult(BigDecimal collected, int percent, String status) {
            this.collected = collected;
            this.percent = percent;
            this.status = status;
        }
    }

    public ContributionResult add(int wishId, int contributorId, BigDecimal amount) throws SQLException {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new SQLException("INVALID_DATA");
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
                            throw new SQLException("WISH_NOT_FOUND");
                        }
                        price = rs.getBigDecimal("price");
                        collected = rs.getBigDecimal("collected_amount");
                        status = rs.getString("status");
                    }
                }

                if ("FUNDED".equals(status)) {
                    throw new SQLException("ITEM_COMPLETE");
                }
                BigDecimal missing = price.subtract(collected);
                if (amount.compareTo(missing) > 0) {
                    throw new SQLException("AMOUNT_TOO_BIG");
                }
                BigDecimal min = price.multiply(FIVE_PERCENT).max(MIN_CONTRIBUTION);
                if (amount.compareTo(min) < 0) {
                    throw new SQLException("AMOUNT_TOO_SMALL");
                }

                try (PreparedStatement ps = con.prepareStatement(
                        "INSERT INTO contributions (wish_item_id, contributor_id, amount) VALUES (?, ?, ?)")) {
                    ps.setInt(1, wishId);
                    ps.setInt(2, contributorId);
                    ps.setBigDecimal(3, amount);
                    ps.executeUpdate();
                }

                BigDecimal newCollected = collected.add(amount);
                String newStatus = newCollected.compareTo(price) == 0 ? "FUNDED" : "COLLECTING";

                if ("FUNDED".equals(newStatus)) {
                    try (PreparedStatement ps = con.prepareStatement(
                            "UPDATE wish_items SET collected_amount = ?, status = 'FUNDED', completed_at = CURRENT_TIMESTAMP WHERE id = ?")) {
                        ps.setBigDecimal(1, newCollected);
                        ps.setInt(2, wishId);
                        ps.executeUpdate();
                    }
                } else {
                    try (PreparedStatement ps = con.prepareStatement(
                            "UPDATE wish_items SET collected_amount = ?, status = 'COLLECTING' WHERE id = ?")) {
                        ps.setBigDecimal(1, newCollected);
                        ps.setInt(2, wishId);
                        ps.executeUpdate();
                    }
                }

                con.commit();

                int percent = newCollected.multiply(BigDecimal.valueOf(100))
                        .divide(price, 0, RoundingMode.DOWN).intValue();
                return new ContributionResult(newCollected, percent, newStatus);

            } catch (SQLException e) {
                con.rollback();
                throw e;
            } finally {
                con.setAutoCommit(true);
            }
        }
    }
}
