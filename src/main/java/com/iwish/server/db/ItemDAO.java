package com.iwish.server.db;

import com.iwish.server.model.CatalogItem;
import com.iwish.server.net.Protocol;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class ItemDAO {
    private static final Set<String> VALID_CATEGORIES =
            Set.of("TECH", "HOME", "BOOKS", "FASHION", "OTHER");
    private static final BigDecimal MAX_CATALOG_PRICE = new BigDecimal("99999999.99");

    public static final String HAS_WISHES = "HAS_WISHES";
    public static final String IN_USE = "IN_USE";

    public static class AddItemResult {
        public final boolean ok;
        public final String code;
        public final int itemId;

        private AddItemResult(boolean ok, String code, int itemId) {
            this.ok = ok;
            this.code = code;
            this.itemId = itemId;
        }

        public static AddItemResult success(int itemId) {
            return new AddItemResult(true, null, itemId);
        }

        public static AddItemResult error(String code) {
            return new AddItemResult(false, code, 0);
        }
    }

    public static class CatalogMutationResult {
        public final boolean ok;
        public final String code;
        public final int itemId;
        public final int wishCount;

        private CatalogMutationResult(boolean ok, String code, int itemId, int wishCount) {
            this.ok = ok;
            this.code = code;
            this.itemId = itemId;
            this.wishCount = wishCount;
        }

        public static CatalogMutationResult success(int itemId) {
            return new CatalogMutationResult(true, null, itemId, 0);
        }

        public static CatalogMutationResult error(String code, int itemId) {
            return new CatalogMutationResult(false, code, itemId, 0);
        }

        public static CatalogMutationResult inUse(int itemId, int wishCount) {
            return new CatalogMutationResult(false, HAS_WISHES, itemId, wishCount);
        }
    }

    private static boolean isValidPrice(BigDecimal price) {
        if (price == null || price.compareTo(BigDecimal.ZERO) <= 0) {
            return false;
        }
        if (price.compareTo(MAX_CATALOG_PRICE) > 0) {
            return false;
        }
        BigDecimal normalized = price.stripTrailingZeros();
        int effectiveScale = Math.max(normalized.scale(), 0);
        return effectiveScale <= 2;
    }

    public List<CatalogItem> listAll() throws SQLException {
        return search(null, null);
    }

    public List<CatalogItem> search(String query, String category) throws SQLException {
        List<CatalogItem> items = new ArrayList<>();

        StringBuilder sql = new StringBuilder(
                "SELECT id, name, description, category, price, image_path, created_at "
              + "FROM catalog_items WHERE 1=1");

        List<Object> params = new ArrayList<>();

        String normalizedCategory = (category == null || category.isBlank() || "ALL".equalsIgnoreCase(category.trim()))
                ? null
                : category.trim().toUpperCase();

        if (normalizedCategory != null) {
            sql.append(" AND category = ?");
            params.add(normalizedCategory);
        }

        if (query != null && !query.trim().isEmpty()) {
            String pattern = likePattern(query);
            sql.append(" AND (LOWER(name) LIKE ? ESCAPE '!' OR LOWER(description) LIKE ? ESCAPE '!')");
            params.add(pattern);
            params.add(pattern);
        }

        sql.append(" ORDER BY name, id");

        try (Connection con = Db.connect();
             PreparedStatement ps = con.prepareStatement(sql.toString())) {

            for (int i = 0; i < params.size(); i++) {
                ps.setObject(i + 1, params.get(i));
            }

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    items.add(mapCatalogItem(rs));
                }
            }
        }

        return items;
    }

    public CatalogItem findById(int itemId) throws SQLException {
        String sql =
                "SELECT id, name, description, category, price, image_path, created_at "
              + "FROM catalog_items WHERE id = ?";

        try (Connection con = Db.connect();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setInt(1, itemId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return mapCatalogItem(rs);
                }
                return null;
            }
        }
    }

    /** The ids of the items that came from the web service, so they are not imported twice. */
    public Set<String> importedIds() throws SQLException {
        Set<String> ids = new HashSet<>();
        try (Connection con = Db.connect();
             PreparedStatement ps = con.prepareStatement(
                     "SELECT source_id FROM catalog_items WHERE source = 'API'");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                ids.add(rs.getString(1));
            }
        }
        return ids;
    }

    public AddItemResult addItem(String name, String description, String category,
                               BigDecimal price, String imagePath) throws SQLException {
        return insert(name, description, category, price, imagePath, "ADMIN", null);
    }

    /** An item from the web service (CatalogImporter). */
    public AddItemResult addImported(String name, String description, String category,
                               BigDecimal price, String imagePath, String sourceId) throws SQLException {
        return insert(name, description, category, price, imagePath, "API", sourceId);
    }

    private AddItemResult insert(String name, String description, String category, BigDecimal price,
                               String imagePath, String source, String sourceId) throws SQLException {
        if (name == null || name.trim().isEmpty() || name.trim().length() > 150) {
            return AddItemResult.error(Protocol.INVALID_DATA);
        }
        if (category == null || !VALID_CATEGORIES.contains(category.trim().toUpperCase())) {
            return AddItemResult.error(Protocol.INVALID_DATA);
        }
        if (!isValidPrice(price)) {
            return AddItemResult.error(Protocol.INVALID_PRICE);
        }

        String cleanName = name.trim();
        String cleanDesc = (description == null || description.isBlank()) ? null : description.trim();
        if (cleanDesc != null && cleanDesc.length() > 1000) {
            return AddItemResult.error(Protocol.INVALID_DATA);
        }
        String cleanCategory = category.trim().toUpperCase();
        String cleanImage = (imagePath == null || imagePath.isBlank()) ? null : imagePath.trim();
        if (cleanImage != null && cleanImage.length() > 255) {
            return AddItemResult.error(Protocol.INVALID_DATA);
        }

        String sql =
                "INSERT INTO catalog_items (name, description, category, price, image_path, source, source_id) "
              + "VALUES (?, ?, ?, ?, ?, ?, ?)";

        try (Connection con = Db.connect();
             PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {

            ps.setString(1, cleanName);
            ps.setString(2, cleanDesc);
            ps.setString(3, cleanCategory);
            ps.setBigDecimal(4, price);
            ps.setString(5, cleanImage);
            ps.setString(6, source);
            ps.setString(7, sourceId);
            ps.executeUpdate();

            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new SQLException("Inserting catalog item failed, no ID obtained.");
                }
                return AddItemResult.success(keys.getInt(1));
            }
        }
    }

    public CatalogMutationResult updateCatalog(int itemId, String name, String description,
                                             String category, BigDecimal price, String imagePath)
            throws SQLException {
        if (itemId <= 0) {
            return CatalogMutationResult.error(Protocol.INVALID_DATA, itemId);
        }
        if (name == null || name.trim().isEmpty() || name.trim().length() > 150) {
            return CatalogMutationResult.error(Protocol.INVALID_DATA, itemId);
        }
        if (category == null || !VALID_CATEGORIES.contains(category.trim().toUpperCase())) {
            return CatalogMutationResult.error(Protocol.INVALID_DATA, itemId);
        }
        if (!isValidPrice(price)) {
            return CatalogMutationResult.error(Protocol.INVALID_PRICE, itemId);
        }

        String cleanName = name.trim();
        String cleanDesc = (description == null || description.isBlank()) ? null : description.trim();
        if (cleanDesc != null && cleanDesc.length() > 1000) {
            return CatalogMutationResult.error(Protocol.INVALID_DATA, itemId);
        }
        String cleanCategory = category.trim().toUpperCase();
        String cleanImage = (imagePath == null || imagePath.isBlank()) ? null : imagePath.trim();
        if (cleanImage != null && cleanImage.length() > 255) {
            return CatalogMutationResult.error(Protocol.INVALID_DATA, itemId);
        }

        String sql =
                "UPDATE catalog_items "
              + "SET name = ?, description = ?, category = ?, price = ?, image_path = ? "
              + "WHERE id = ?";

        try (Connection con = Db.connect();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setString(1, cleanName);
            ps.setString(2, cleanDesc);
            ps.setString(3, cleanCategory);
            ps.setBigDecimal(4, price);
            ps.setString(5, cleanImage);
            ps.setInt(6, itemId);

            if (ps.executeUpdate() == 0) {
                return CatalogMutationResult.error(Protocol.NOT_FOUND, itemId);
            }
            return CatalogMutationResult.success(itemId);
        }
    }

    public CatalogMutationResult deleteCatalog(int itemId) throws SQLException {
        if (itemId <= 0) {
            return CatalogMutationResult.error(Protocol.INVALID_DATA, itemId);
        }

        try (Connection con = Db.connect()) {
            con.setAutoCommit(false);
            try {
                String existsSql = "SELECT id FROM catalog_items WHERE id = ?";
                try (PreparedStatement ps = con.prepareStatement(existsSql)) {
                    ps.setInt(1, itemId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            con.rollback();
                            return CatalogMutationResult.error(Protocol.NOT_FOUND, itemId);
                        }
                    }
                }

                String wishCountSql = "SELECT COUNT(*) FROM wish_items WHERE catalog_item_id = ?";
                int wishCount;
                try (PreparedStatement ps = con.prepareStatement(wishCountSql)) {
                    ps.setInt(1, itemId);
                    try (ResultSet rs = ps.executeQuery()) {
                        rs.next();
                        wishCount = rs.getInt(1);
                    }
                }

                if (wishCount > 0) {
                    con.rollback();
                    return CatalogMutationResult.inUse(itemId, wishCount);
                }

                String deleteSql = "DELETE FROM catalog_items WHERE id = ?";
                try (PreparedStatement ps = con.prepareStatement(deleteSql)) {
                    ps.setInt(1, itemId);
                    if (ps.executeUpdate() == 0) {
                        con.rollback();
                        return CatalogMutationResult.error(Protocol.NOT_FOUND, itemId);
                    }
                }

                con.commit();
                return CatalogMutationResult.success(itemId);
            } catch (SQLException e) {
                con.rollback();
                if ("23503".equals(e.getSQLState())) {
                    return CatalogMutationResult.inUse(itemId, 1);
                }
                throw e;
            } finally {
                con.setAutoCommit(true);
            }
        }
    }

    private static CatalogItem mapCatalogItem(ResultSet rs) throws SQLException {
        CatalogItem item = new CatalogItem();
        item.setId(rs.getInt("id"));
        item.setName(rs.getString("name"));
        item.setDescription(rs.getString("description"));
        item.setCategory(rs.getString("category"));
        item.setPrice(rs.getBigDecimal("price"));
        item.setImagePath(rs.getString("image_path"));

        Timestamp created = rs.getTimestamp("created_at");
        if (created != null) {
            item.setCreatedAt(created.toLocalDateTime());
        }
        return item;
    }

    private static String likePattern(String text) {
        String safe = text.trim().toLowerCase()
                .replace("!", "!!").replace("%", "!%").replace("_", "!_");
        return "%" + safe + "%";
    }
}