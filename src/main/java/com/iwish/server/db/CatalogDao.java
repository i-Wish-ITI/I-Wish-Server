package com.iwish.server.db;

import com.iwish.server.model.CatalogEntry;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** Catalog manager: list, insert, update, delete, count. */
public class CatalogDao {

    public List<CatalogEntry> findAll() throws SQLException {
        String sql = "SELECT id, name, description, category, price FROM catalog_items ORDER BY name";
        List<CatalogEntry> items = new ArrayList<>();
        try (Connection con = Db.getConnection();
             PreparedStatement ps = con.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                items.add(new CatalogEntry(
                        rs.getInt("id"),
                        rs.getString("name"),
                        rs.getString("description"),
                        rs.getString("category"),
                        rs.getBigDecimal("price")));
            }
        }
        return items;
    }

    /** Inserts the item and returns the new id. */
    public int insert(CatalogEntry item) throws SQLException {
        String sql = "INSERT INTO catalog_items (name, description, category, price) VALUES (?, ?, ?, ?)";
        try (Connection con = Db.getConnection();
             PreparedStatement ps = con.prepareStatement(sql, java.sql.Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, item.name());
            ps.setString(2, item.description());
            ps.setString(3, item.category());
            ps.setBigDecimal(4, item.price());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                return keys.next() ? keys.getInt(1) : 0;
            }
        }
    }

    public void update(CatalogEntry item) throws SQLException {
        String sql = "UPDATE catalog_items SET name = ?, description = ?, category = ?, price = ? WHERE id = ?";
        try (Connection con = Db.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, item.name());
            ps.setString(2, item.description());
            ps.setString(3, item.category());
            ps.setBigDecimal(4, item.price());
            ps.setInt(5, item.id());
            ps.executeUpdate();
        }
    }

    /** Throws SQLException with state 23503 (see Db.isForeignKeyViolation) when a wish uses the item. */
    public void delete(int id) throws SQLException {
        try (Connection con = Db.getConnection();
             PreparedStatement ps = con.prepareStatement("DELETE FROM catalog_items WHERE id = ?")) {
            ps.setInt(1, id);
            ps.executeUpdate();
        }
    }

    /** How many wish items point at this catalog item (used for the "cannot delete" message). */
    public int countWishes(int id) throws SQLException {
        try (Connection con = Db.getConnection();
             PreparedStatement ps = con.prepareStatement("SELECT COUNT(*) FROM wish_items WHERE catalog_item_id = ?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    public int count() throws SQLException {
        try (Connection con = Db.getConnection();
             PreparedStatement ps = con.prepareStatement("SELECT COUNT(*) FROM catalog_items");
             ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getInt(1);
        }
    }
}
