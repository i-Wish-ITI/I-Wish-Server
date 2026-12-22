package com.iwish.server.db;

import com.iwish.server.model.Contribution;
import com.iwish.server.model.User;
import com.iwish.server.model.WishItem;
import com.iwish.server.net.Protocol;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class WishDAO {

    public static class WishMutationResult {
        public final boolean ok;
        public final String code;
        public final int wishId;
        public final Map<String, Object> data = new LinkedHashMap<>();

        private WishMutationResult(boolean ok, String code, int wishId) {
            this.ok = ok;
            this.code = code;
            this.wishId = wishId;
        }

        public static WishMutationResult success(int wishId) {
            return new WishMutationResult(true, null, wishId);
        }

        public static WishMutationResult error(String code) {
            return new WishMutationResult(false, code, 0);
        }

        public WishMutationResult with(String key, Object value) {
            data.put(key, value);
            return this;
        }
    }
    
    private static final BigDecimal MAX_WISH_PRICE = new BigDecimal("99999999.99");
    
    private static boolean isValidPrice(BigDecimal price) {
        if (price == null || price.compareTo(BigDecimal.ZERO) <= 0) {
            return false;
        }
        if (price.compareTo(MAX_WISH_PRICE) > 0) {
            return false;
        }
        BigDecimal normalized = price.stripTrailingZeros();
        int effectiveScale = Math.max(normalized.scale(), 0);
        return effectiveScale <= 2;
    }

    public WishMutationResult addWish(int ownerId, int catalogItemId, BigDecimal price, String note)
            throws SQLException {
        if (!isValidPrice(price)) {
            return WishMutationResult.error(Protocol.INVALID_PRICE);
        }

        String cleanNote = (note == null || note.isBlank()) ? null : note.trim();
        if (cleanNote != null && cleanNote.length() > 120) {
            return WishMutationResult.error(Protocol.INVALID_DATA);
        }

        try (Connection con = Db.connect()) {
            con.setAutoCommit(false);
            try {
                // Verify catalog item exists
                String catSql = "SELECT 1 FROM catalog_items WHERE id = ?";
                try (PreparedStatement ps = con.prepareStatement(catSql)) {
                    ps.setInt(1, catalogItemId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            con.rollback();
                            return WishMutationResult.error(Protocol.NOT_FOUND);
                        }
                    }
                }

                // Check duplicate wish for same owner + catalog item
                String dupSql = "SELECT 1 FROM wish_items WHERE owner_id = ? AND catalog_item_id = ?";
                try (PreparedStatement ps = con.prepareStatement(dupSql)) {
                    ps.setInt(1, ownerId);
                    ps.setInt(2, catalogItemId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            con.rollback();
                            return WishMutationResult.error(Protocol.DUPLICATE_ITEM);
                        }
                    }
                }

                String insertSql =
                        "INSERT INTO wish_items (owner_id, catalog_item_id, price, note, collected_amount, status) "
                      + "VALUES (?, ?, ?, ?, 0.00, 'OPEN')";

                int wishId;
                try (PreparedStatement ps = con.prepareStatement(insertSql, Statement.RETURN_GENERATED_KEYS)) {
                    ps.setInt(1, ownerId);
                    ps.setInt(2, catalogItemId);
                    ps.setBigDecimal(3, price);
                    ps.setString(4, cleanNote);
                    ps.executeUpdate();

                    try (ResultSet keys = ps.getGeneratedKeys()) {
                        if (!keys.next()) {
                            con.rollback();
                            throw new SQLException("Creating wish item failed, no ID obtained.");
                        }
                        wishId = keys.getInt(1);
                    }
                }

                con.commit();
                return WishMutationResult.success(wishId);

            } catch (SQLException e) {
                con.rollback();
                if ("23505".equals(e.getSQLState())) {
                    return WishMutationResult.error(Protocol.DUPLICATE_ITEM);
                }
                throw e;
            } finally {
                con.setAutoCommit(true);
            }
        }
    }

    public WishMutationResult updateWish(int wishId, int requesterId, BigDecimal newPrice, String note)
        throws SQLException {

        WishMutationResult result;
        do {
            result = tryUpdateWish(wishId, requesterId, newPrice, note);
        } while (result == null);
        return result;
    }

    /** One try. Null when someone chipped in between the SELECT and the UPDATE. */
    private WishMutationResult tryUpdateWish(int wishId, int requesterId, BigDecimal newPrice, String note)
        throws SQLException {
        
        if (!isValidPrice(newPrice)) {
            return WishMutationResult.error(Protocol.INVALID_PRICE);
        }

        String cleanNote = (note == null || note.isBlank()) ? null : note.trim();
        if (cleanNote != null && cleanNote.length() > 120) {
            return WishMutationResult.error(Protocol.INVALID_DATA);
        }

        String selectSql =
                "SELECT owner_id, price, collected_amount, status "
              + "FROM wish_items WHERE id = ? FOR UPDATE";

        String sumSql =
                "SELECT COALESCE(SUM(amount), 0) AS total_collected "
              + "FROM contributions WHERE wish_item_id = ?";

        String updateSql =
                "UPDATE wish_items "
              + "SET price = ?, "
              + "note = ?, "
              + "status = CASE "
              + "    WHEN status = 'FUNDED' OR collected_amount >= ? THEN 'FUNDED' "
              + "    WHEN collected_amount > 0 THEN 'COLLECTING' "
              + "    ELSE 'OPEN' "
              + "END, "
              + "completed_at = CASE "
              + "    WHEN (status = 'FUNDED' OR collected_amount >= ?) "
              + "         AND completed_at IS NULL "
              + "    THEN CURRENT_TIMESTAMP "
              + "    ELSE completed_at "
              + "END "
              + "WHERE id = ? AND owner_id = ? AND collected_amount = ?";

        try (Connection con = Db.connect()) {
            con.setAutoCommit(false);
            try {
                int ownerId;
                BigDecimal currentPrice;
                BigDecimal collectedColumn;
                String currentStatus;

                try (PreparedStatement ps = con.prepareStatement(selectSql)) {
                    ps.setInt(1, wishId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            con.rollback();
                            return WishMutationResult.error(Protocol.NOT_FOUND);
                        }
                        ownerId = rs.getInt("owner_id");
                        currentPrice = rs.getBigDecimal("price");
                        collectedColumn = rs.getBigDecimal("collected_amount");
                        currentStatus = rs.getString("status");
                    }
                }

                if (ownerId != requesterId) {
                    con.rollback();
                    return WishMutationResult.error(Protocol.NOT_OWNER);
                }

                boolean priceChanged = currentPrice == null || newPrice.compareTo(currentPrice) != 0;
                if ("FUNDED".equals(currentStatus) && priceChanged) {
                    con.rollback();
                    return WishMutationResult.error(Protocol.INVALID_DATA);
                }

                BigDecimal sumCollected = BigDecimal.ZERO;
                try (PreparedStatement ps = con.prepareStatement(sumSql)) {
                    ps.setInt(1, wishId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next() && rs.getBigDecimal("total_collected") != null) {
                            sumCollected = rs.getBigDecimal("total_collected");
                        }
                    }
                }

                BigDecimal effectiveCollected = sumCollected.max(
                        collectedColumn == null ? BigDecimal.ZERO : collectedColumn);

                if (newPrice.compareTo(effectiveCollected) <= 0) {
                    con.rollback();
                    return WishMutationResult.error(Protocol.PRICE_BELOW_COLLECTED)
                            .with("collected", effectiveCollected);
                }

                try (PreparedStatement ps = con.prepareStatement(updateSql)) {
                    ps.setBigDecimal(1, newPrice);
                    ps.setString(2, cleanNote);
                    ps.setBigDecimal(3, newPrice);
                    ps.setBigDecimal(4, newPrice);
                    ps.setInt(5, wishId);
                    ps.setInt(6, ownerId);
                    ps.setBigDecimal(7, collectedColumn);

                    if (ps.executeUpdate() == 0) {
                        // The amount changed since the SELECT: start again with the new one
                        con.rollback();
                        return null;
                    }
                }

                String updatedStatus;
                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT status FROM wish_items WHERE id = ?")) {
                    ps.setInt(1, wishId);

                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            throw new SQLException("Updated wish was not found.");
                        }
                        updatedStatus = rs.getString("status");
                    }
                }

                con.commit();
                return WishMutationResult.success(wishId)
                    .with("old_price", currentPrice)
                    .with("new_price", newPrice)
                    .with("price_changed", priceChanged)
                    .with("collected", effectiveCollected)
                    .with("status", updatedStatus);
                
            } catch (SQLException e) {
                con.rollback();
                throw e;
            } finally {
                con.setAutoCommit(true);
            }
        }
    }

    public WishMutationResult deleteWish(int wishId, int requesterId) throws SQLException {
        try (Connection con = Db.connect()) {
            con.setAutoCommit(false);
            try {
                int ownerId;
                String selectSql = "SELECT owner_id FROM wish_items WHERE id = ? FOR UPDATE";

                try (PreparedStatement ps = con.prepareStatement(selectSql)) {
                    ps.setInt(1, wishId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            con.rollback();
                            return WishMutationResult.error(Protocol.NOT_FOUND);
                        }
                        ownerId = rs.getInt("owner_id");
                    }
                }

                if (ownerId != requesterId) {
                    con.rollback();
                    return WishMutationResult.error(Protocol.NOT_OWNER);
                }

                // Only allow deletion if there are no contributions
                String statsSql =
                        "SELECT COUNT(*) AS cnt, COALESCE(SUM(amount), 0) AS total "
                      + "FROM contributions WHERE wish_item_id = ?";

                int count;
                BigDecimal total;
                try (PreparedStatement ps = con.prepareStatement(statsSql)) {
                    ps.setInt(1, wishId);
                    try (ResultSet rs = ps.executeQuery()) {
                        rs.next();
                        count = rs.getInt("cnt");
                        total = rs.getBigDecimal("total");
                    }
                }

                if (count > 0) {
                    con.rollback();
                    return WishMutationResult.error(Protocol.HAS_CONTRIBUTIONS)
                            .with("count", count)
                            .with("total", total);
                }

                // Clean up dependent rows that do not cascade automatically before deleting wish
                try (PreparedStatement ps = con.prepareStatement(
                        "DELETE FROM gift_chat_members WHERE wish_item_id = ?")) {
                    ps.setInt(1, wishId);
                    ps.executeUpdate();
                }

                try (PreparedStatement ps = con.prepareStatement(
                        "DELETE FROM notifications WHERE wish_item_id = ?")) {
                    ps.setInt(1, wishId);
                    ps.executeUpdate();
                }

                try (PreparedStatement ps = con.prepareStatement(
                        "DELETE FROM wish_items WHERE id = ?")) {
                    ps.setInt(1, wishId);
                    ps.executeUpdate();
                }

                con.commit();
                return WishMutationResult.success(wishId);

            } catch (SQLException e) {
                con.rollback();
                throw e;
            } finally {
                con.setAutoCommit(true);
            }
        }
    }

    public List<WishItem> getMyWishes(int ownerId) throws SQLException {
        String sql =
                "SELECT w.id, w.owner_id, w.catalog_item_id, c.name, c.description, c.category, c.image_path, "
              + "w.price, w.note, COALESCE(SUM(co.amount), 0) AS collected_sum, w.status, w.created_at, w.completed_at "
              + "FROM wish_items w "
              + "JOIN catalog_items c ON w.catalog_item_id = c.id "
              + "LEFT JOIN contributions co ON co.wish_item_id = w.id "
              + "WHERE w.owner_id = ? "
              + "GROUP BY w.id, w.owner_id, w.catalog_item_id, c.name, c.description, c.category, c.image_path, "
              + "w.price, w.note, w.status, w.created_at, w.completed_at "
              + "ORDER BY w.created_at DESC, w.id DESC";

        List<WishItem> wishes = new ArrayList<>();
        try (Connection con = Db.connect();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setInt(1, ownerId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    wishes.add(mapWishItem(rs, false));
                }
            }
        }
        return wishes;
    }

    public List<WishItem> getFriendWishes(int friendId) throws SQLException {
        String sql =
                "SELECT w.id, w.owner_id, w.catalog_item_id, c.name, c.description, c.category, c.image_path, "
              + "w.price, w.note, COALESCE(SUM(co.amount), 0) AS collected_sum, w.status, w.created_at, w.completed_at "
              + "FROM wish_items w "
              + "JOIN catalog_items c ON w.catalog_item_id = c.id "
              + "LEFT JOIN contributions co ON co.wish_item_id = w.id "
              + "WHERE w.owner_id = ? "
              + "GROUP BY w.id, w.owner_id, w.catalog_item_id, c.name, c.description, c.category, c.image_path, "
              + "w.price, w.note, w.status, w.created_at, w.completed_at "
              + "ORDER BY w.created_at DESC, w.id DESC";

        List<WishItem> wishes = new ArrayList<>();
        Map<Integer, WishItem> byId = new LinkedHashMap<>();

        try (Connection con = Db.connect()) {
            try (PreparedStatement ps = con.prepareStatement(sql)) {
                ps.setInt(1, friendId);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        WishItem wish = mapWishItem(rs, true);
                        wishes.add(wish);
                        byId.put(wish.getId(), wish);
                    }
                }
            }

            if (!byId.isEmpty()) {
                populateContributors(con, byId);
            }
        }

        return wishes;
    }

    private static void populateContributors(Connection con, Map<Integer, WishItem> wishesById)
        throws SQLException {

        StringBuilder placeholders = new StringBuilder();

        for (int i = 0; i < wishesById.size(); i++) {
            if (i > 0) {
                placeholders.append(", ");
            }
            placeholders.append("?");
        }

        String sql =
                "SELECT co.wish_item_id, co.contributor_id, u.full_name, "
              + "SUM(co.amount) AS total_amount "
              + "FROM contributions co "
              + "JOIN users u ON co.contributor_id = u.id "
              + "WHERE co.wish_item_id IN (" + placeholders + ") "
              + "GROUP BY co.wish_item_id, co.contributor_id, u.full_name "
              + "ORDER BY co.wish_item_id, total_amount DESC, u.full_name";

        Map<Integer, List<Contribution>> grouped = new HashMap<>();

        try (PreparedStatement ps = con.prepareStatement(sql)) {

            int idx = 1;

            for (Integer wishId : wishesById.keySet()) {
                ps.setInt(idx++, wishId);
            }

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {

                    Contribution contribution = new Contribution(
                            rs.getInt("contributor_id"),
                            rs.getString("full_name"),
                            rs.getBigDecimal("total_amount")
                    );

                    int wishId = rs.getInt("wish_item_id");

                    grouped.computeIfAbsent(wishId, k -> new ArrayList<>())
                           .add(contribution);
                }
            }
        }

        for (Map.Entry<Integer, List<Contribution>> entry : grouped.entrySet()) {
            WishItem wish = wishesById.get(entry.getKey());

            if (wish != null) {
                wish.setContributors(entry.getValue());
            }
        }
    }

    private static WishItem mapWishItem(ResultSet rs, boolean includeContributors) throws SQLException {
        WishItem wish = new WishItem();
        wish.setId(rs.getInt("id"));
        wish.setOwnerId(rs.getInt("owner_id"));
        wish.setCatalogItemId(rs.getInt("catalog_item_id"));
        wish.setName(rs.getString("name"));
        wish.setDescription(rs.getString("description"));
        wish.setCategory(rs.getString("category"));
        wish.setImagePath(rs.getString("image_path"));

        BigDecimal price = rs.getBigDecimal("price");
        BigDecimal collected = rs.getBigDecimal("collected_sum");
        if (collected == null) {
            collected = BigDecimal.ZERO;
        }

        wish.setPrice(price);
        wish.setNote(rs.getString("note"));
        wish.setCollected(collected);

        int percent = 0;
        if (price != null && price.compareTo(BigDecimal.ZERO) > 0) {
            percent = collected.multiply(BigDecimal.valueOf(100))
                    .divide(price, 0, RoundingMode.DOWN)
                    .intValue();
            if (percent > 100) {
                percent = 100;
            }
        }
        wish.setPercent(percent);
        wish.setStatus(rs.getString("status"));

        Timestamp created = rs.getTimestamp("created_at");
        if (created != null) {
            wish.setCreatedAt(created.toLocalDateTime());
        }

        Timestamp completed = rs.getTimestamp("completed_at");
        if (completed != null) {
            wish.setCompletedAt(completed.toLocalDateTime());
        }

        if (!includeContributors) {
            wish.setContributors(new ArrayList<>());
        }

        return wish;
    }
    
    public List<WishItem> getFeed(int userId) throws SQLException {

        String sql =
                "SELECT w.id, w.owner_id, w.catalog_item_id, "
              + "c.name, c.description, c.category, c.image_path, "
              + "w.price, w.note, "
              + "COALESCE(SUM(co.amount), 0) AS collected_sum, "
              + "w.status, w.created_at, w.completed_at "
              + "FROM wish_items w "
              + "JOIN catalog_items c ON w.catalog_item_id = c.id "
              + "JOIN friendships f ON "
              + "((f.user_a_id = ? AND f.user_b_id = w.owner_id) "
              + "OR (f.user_b_id = ? AND f.user_a_id = w.owner_id)) "
              + "LEFT JOIN contributions co ON co.wish_item_id = w.id "
              + "GROUP BY w.id, w.owner_id, w.catalog_item_id, "
              + "c.name, c.description, c.category, c.image_path, "
              + "w.price, w.note, w.status, w.created_at, w.completed_at "
              + "ORDER BY w.created_at DESC, w.id DESC";

        List<WishItem> result = new ArrayList<>();
        Map<Integer, WishItem> byId = new LinkedHashMap<>();

        try (Connection con = Db.connect();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setInt(1, userId);
            ps.setInt(2, userId);

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    WishItem wish = mapWishItem(rs, true);
                    result.add(wish);
                    byId.put(wish.getId(), wish);
                }
            }

            if (!byId.isEmpty()) {
                populateContributors(con, byId);
            }
        }

        return result;
    }
}