package com.iwish.server.db;

import com.iwish.server.model.Notification;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
     
/** Notifications: create, list for a user, and mark read. */
public class NotificationDAO {

    public int create(int userId, String type, Integer wishItemId, Integer fromUserId,
                      String message, BigDecimal amount, Integer percent, String videoKey) throws SQLException {
        String sql = "INSERT INTO notifications (user_id, type, wish_item_id, from_user_id, "
                + "message, amount, percent, video_key) VALUES (?, ?, ?, ?, ?, ?, ?, ?)";
        try (Connection con = Db.connect();
             PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, userId);
            ps.setString(2, type);
            setNullableInt(ps, 3, wishItemId);
            setNullableInt(ps, 4, fromUserId);
            ps.setString(5, message);
            setNullableDecimal(ps, 6, amount);
            setNullableInt(ps, 7, percent);
            ps.setString(8, videoKey);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                return keys.next() ? keys.getInt(1) : -1;
            }
        }
    }

    /** Newest first, in the shape GET_NOTIFICATIONS sends. */
    public List<Notification> listForUser(int userId) throws SQLException {
        List<Notification> list = new ArrayList<>();
        String sql = "SELECT n.id, n.type, n.message, n.wish_item_id, "
                + "u.full_name AS from_name, n.is_read, n.created_at "
                + "FROM notifications n LEFT JOIN users u ON u.id = n.from_user_id "
                + "WHERE n.user_id = ? ORDER BY n.created_at DESC";
        try (Connection con = Db.connect();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new Notification(
                            rs.getInt("id"),
                            rs.getString("type"),
                            rs.getString("message"),
                            (Integer) rs.getObject("wish_item_id"),
                            rs.getString("from_name"),
                            rs.getInt("is_read") != 0,
                            rs.getTimestamp("created_at").toLocalDateTime()));
                }
            }
        }
        return list;
    }

    /** The congratulations clip stored on a wish's GIFT_READY row, or null when that row has none. */
    public String giftReadyVideoKey(int wishId, int ownerId) throws SQLException {
        String sql = "SELECT video_key FROM notifications "
                + "WHERE wish_item_id = ? AND user_id = ? AND type = 'GIFT_READY' "
                + "AND video_key IS NOT NULL ORDER BY id DESC FETCH FIRST 1 ROWS ONLY";
        try (Connection con = Db.connect();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, wishId);
            ps.setInt(2, ownerId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    /** For the Alerts badge, sent with the LOGIN reply. */
    public int countUnread(int userId) throws SQLException {
        try (Connection con = Db.connect();
             PreparedStatement ps = con.prepareStatement(
                     "SELECT COUNT(*) FROM notifications WHERE user_id = ? AND is_read = 0")) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    public boolean markRead(int notificationId, int userId) throws SQLException {
        try (Connection con = Db.connect();
             PreparedStatement ps = con.prepareStatement(
                     "UPDATE notifications SET is_read = 1 WHERE id = ? AND user_id = ?")) {
            ps.setInt(1, notificationId);
            ps.setInt(2, userId);
            return ps.executeUpdate() == 1;
        }
    }

    public int markAllRead(int userId) throws SQLException {
        try (Connection con = Db.connect();
             PreparedStatement ps = con.prepareStatement(
                     "UPDATE notifications SET is_read = 1 WHERE user_id = ? AND is_read = 0")) {
            ps.setInt(1, userId);
            return ps.executeUpdate();
        }
    }

    private static void setNullableInt(PreparedStatement ps, int index, Integer value) throws SQLException {
        if (value == null) {
            ps.setNull(index, Types.INTEGER);
        } else {
            ps.setInt(index, value);
        }
    }

    private static void setNullableDecimal(PreparedStatement ps, int index, BigDecimal value) throws SQLException {
        if (value == null) {
            ps.setNull(index, Types.DECIMAL);
        } else {
            ps.setBigDecimal(index, value);
        }
    }
}
