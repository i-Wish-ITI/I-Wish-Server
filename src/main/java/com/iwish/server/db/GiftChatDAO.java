package com.iwish.server.db;

import com.iwish.server.model.User;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * Who is in the secret chat of each wish (gift_chat_members). The messages are in files, see ChatFiles.
 * A member counts only while they are a friend of the wish owner, and the owner never counts,
 * so someone who was removed by the owner stops seeing the plan.
 */
public class GiftChatDAO {

    // Used by every query here: g = member row, w = wish
    private static final String VALID_MEMBER =
            "FROM gift_chat_members g "
          + "JOIN wish_items w ON w.id = g.wish_item_id "
          + "JOIN friendships f ON (f.user_a_id = g.user_id AND f.user_b_id = w.owner_id) "
          + "OR (f.user_b_id = g.user_id AND f.user_a_id = w.owner_id) ";

    /** The wish a secret chat is about. */
    public static class Plan {
        public int wishId;
        public int ownerId;
        public String ownerName;
        public String itemName;
        public BigDecimal price;
        public BigDecimal collected;
        public String status;
    }

    /** The members of one secret chat, in the order they joined. */
    public List<User> members(int wishId) throws SQLException {
        String sql = "SELECT u.id, u.full_name, u.avatar " + VALID_MEMBER
                + "JOIN users u ON u.id = g.user_id "
                + "WHERE g.wish_item_id = ? AND g.user_id <> w.owner_id "
                + "ORDER BY g.joined_at, u.id";
        List<User> members = new ArrayList<>();
        try (Connection con = Db.connect();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, wishId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    User user = new User();
                    user.setId(rs.getInt("id"));
                    user.setFullName(rs.getString("full_name"));
                    user.setAvatar(rs.getString("avatar"));
                    members.add(user);
                }
            }
        }
        return members;
    }

    /** Every secret chat this user is in. */
    public List<Plan> plansOf(int userId) throws SQLException {
        String sql = "SELECT w.id, w.owner_id, o.full_name, c.name, w.price, w.collected_amount, w.status "
                + VALID_MEMBER
                + "JOIN users o ON o.id = w.owner_id "
                + "JOIN catalog_items c ON c.id = w.catalog_item_id "
                + "WHERE g.user_id = ? AND w.owner_id <> g.user_id "
                + "ORDER BY c.name, w.id";
        List<Plan> plans = new ArrayList<>();
        try (Connection con = Db.connect();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    plans.add(planFrom(rs));
                }
            }
        }
        return plans;
    }

    /** One wish with its owner and item, or null when there is no wish with that id. */
    public Plan find(int wishId) throws SQLException {
        String sql = "SELECT w.id, w.owner_id, o.full_name, c.name, w.price, w.collected_amount, w.status "
                + "FROM wish_items w "
                + "JOIN users o ON o.id = w.owner_id "
                + "JOIN catalog_items c ON c.id = w.catalog_item_id "
                + "WHERE w.id = ?";
        try (Connection con = Db.connect();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, wishId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? planFrom(rs) : null;
            }
        }
    }

    /** Adds the user to the chat. False when they were in it already. */
    public boolean join(int wishId, int userId) throws SQLException {
        String sql = "INSERT INTO gift_chat_members (wish_item_id, user_id) VALUES (?, ?)";
        try (Connection con = Db.connect();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, wishId);
            ps.setInt(2, userId);
            ps.executeUpdate();
            return true;
        } catch (SQLException e) {
            if ("23505".equals(e.getSQLState())) { // the primary key: already a member
                return false;
            }
            throw e;
        }
    }

    private static Plan planFrom(ResultSet rs) throws SQLException {
        Plan plan = new Plan();
        plan.wishId = rs.getInt(1);
        plan.ownerId = rs.getInt(2);
        plan.ownerName = rs.getString(3);
        plan.itemName = rs.getString(4);
        plan.price = rs.getBigDecimal(5);
        plan.collected = rs.getBigDecimal(6);
        plan.status = rs.getString(7);
        return plan;
    }
}
