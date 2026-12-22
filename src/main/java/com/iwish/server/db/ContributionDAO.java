package com.iwish.server.db;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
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
        public final BigDecimal remaining;

        private ContributionResult(boolean ok, String code, BigDecimal collected, int percent, String status,
                                   BigDecimal remaining) {
            this.ok = ok;
            this.code = code;
            this.collected = collected;
            this.percent = percent;
            this.status = status;
            this.remaining = remaining;
        }

        public static ContributionResult success(BigDecimal collected, int percent, String status,
                                                 BigDecimal remaining) {
            return new ContributionResult(true, null, collected, percent, status, remaining);
        }

        public static ContributionResult error(String code) {
            return new ContributionResult(false, code, null, 0, null, null);
        }

        public ContributionResult with(String key, Object value) {
            data.put(key, value);
            return this;
        }
    }

    /** One row of GET_COMPLETION's contributors list: one person and everything they paid. */
    public record Contributor(String fullName, BigDecimal amount) {
    }

    /** Everything GET_COMPLETION reports about a wish, read in one go. */
    public static class Completion {
        public final int ownerId;
        public final String status;
        public final String itemName;
        public final String itemDescription;
        public final String imagePath;
        public final BigDecimal price;
        public final List<Contributor> contributors = new ArrayList<>();

        Completion(int ownerId, String status, String itemName, String itemDescription,
                   String imagePath, BigDecimal price) {
            this.ownerId = ownerId;
            this.status = status;
            this.itemName = itemName;
            this.itemDescription = itemDescription;
            this.imagePath = imagePath;
            this.price = price;
        }
    }

    public ContributionResult add(int wishId, int contributorId, BigDecimal amount) throws SQLException {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0
                || amount.stripTrailingZeros().scale() > 2) { // piasters at most, the column keeps 2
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

                // Read the price again too: the owner may have changed it since the first SELECT
                BigDecimal newCollected;
                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT price, collected_amount FROM wish_items WHERE id = ?")) {
                    ps.setInt(1, wishId);
                    try (ResultSet rs = ps.executeQuery()) {
                        rs.next();
                        price = rs.getBigDecimal("price");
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
                return ContributionResult.success(newCollected, percent, newStatus, price.subtract(newCollected));

            } catch (SQLException e) {
                con.rollback();
                throw e;
            } finally {
                con.setAutoCommit(true);
            }
        }
    }

    /** The owner of a wish, or 0 when there is no wish with that id. */
    public int ownerOf(int wishId) throws SQLException {
        String sql = "SELECT owner_id FROM wish_items WHERE id = ?";
        try (Connection con = Db.connect();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, wishId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    /** Everyone who has chipped in to this wish so far, oldest id first. */
    public List<Integer> contributorsOf(int wishId) throws SQLException {
        String sql = "SELECT DISTINCT contributor_id FROM contributions WHERE wish_item_id = ?";
        List<Integer> ids = new ArrayList<>();
        try (Connection con = Db.connect();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, wishId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    ids.add(rs.getInt(1));
                }
            }
        }
        return ids;
    }

    /** The name of the catalog item behind a wish, for the text of a notification. Empty when missing. */
    public String itemNameOf(int wishId) throws SQLException {
        String sql = "SELECT c.name FROM wish_items w JOIN catalog_items c ON c.id = w.catalog_item_id "
                   + "WHERE w.id = ?";
        try (Connection con = Db.connect();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, wishId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next() || rs.getString(1) == null) {
                    return "";
                }
                return rs.getString(1);
            }
        }
    }

    /**
     * What the owner's congratulations screen needs: the catalog item behind the wish, its price,
     * its status, and everyone who paid. One person appears once, with everything they paid added
     * up, so someone who chipped in twice is not listed twice.
     * Returns null when there is no such wish.
     */
    public Completion completionOf(int wishId) throws SQLException {
        String sql = "SELECT w.owner_id, w.status, w.price, c.name, c.description, c.image_path "
                   + "FROM wish_items w JOIN catalog_items c ON c.id = w.catalog_item_id "
                   + "WHERE w.id = ?";
        Completion out;
        try (Connection con = Db.connect()) {
            try (PreparedStatement ps = con.prepareStatement(sql)) {
                ps.setInt(1, wishId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        return null;
                    }
                    out = new Completion(rs.getInt("owner_id"), rs.getString("status"),
                            rs.getString("name"), rs.getString("description"),
                            rs.getString("image_path"), rs.getBigDecimal("price"));
                }
            }
            String rows = "SELECT u.full_name, SUM(co.amount) AS total FROM contributions co "
                        + "JOIN users u ON u.id = co.contributor_id "
                        + "WHERE co.wish_item_id = ? "
                        + "GROUP BY u.id, u.full_name "
                        + "ORDER BY MIN(co.id)";
            try (PreparedStatement ps = con.prepareStatement(rows)) {
                ps.setInt(1, wishId);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        out.contributors.add(new Contributor(rs.getString(1), rs.getBigDecimal(2)));
                    }
                }
            }
        }
        return out;
    }
}
