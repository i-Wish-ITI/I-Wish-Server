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
import java.util.List;
import java.util.Set;

public class ItemDAO {
    private static final Set<String> VALID_CATEGORIES =
            Set.of("TECH", "HOME", "BOOKS", "FASHION", "OTHER");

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

    public AddItemResult addItem(String name, String description, String category,
                               BigDecimal price, String imagePath) throws SQLException {
        if (name == null || name.trim().isEmpty()) {
            return AddItemResult.error(Protocol.INVALID_DATA);
        }
        if (category == null || !VALID_CATEGORIES.contains(category.trim().toUpperCase())) {
            return AddItemResult.error(Protocol.INVALID_DATA);
        }
        if (price == null || price.compareTo(BigDecimal.ZERO) <= 0) {
            return AddItemResult.error(Protocol.INVALID_PRICE);
        }

        String cleanName = name.trim();
        String cleanDesc = (description == null || description.isBlank()) ? null : description.trim();
        String cleanCategory = category.trim().toUpperCase();
        String cleanImage = (imagePath == null || imagePath.isBlank()) ? null : imagePath.trim();

        String sql =
                "INSERT INTO catalog_items (name, description, category, price, image_path) "
              + "VALUES (?, ?, ?, ?, ?)";

        try (Connection con = Db.connect();
             PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {

            ps.setString(1, cleanName);
            ps.setString(2, cleanDesc);
            ps.setString(3, cleanCategory);
            ps.setBigDecimal(4, price);
            ps.setString(5, cleanImage);
            ps.executeUpdate();

            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new SQLException("Inserting catalog item failed, no ID obtained.");
                }
                return AddItemResult.success(keys.getInt(1));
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