package com.iwish.server.db;

import com.iwish.server.model.UserSummary;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;

/** Read-only access to users for the admin window. */
public class UserAdminDao {

    private static final String SELECT_WITH_WISHES =
            "SELECT u.id, u.full_name, u.email, u.birthday, u.created_at, COUNT(w.id) AS wish_count "
            + "FROM users u LEFT JOIN wish_items w ON w.owner_id = u.id ";
    private static final String GROUP_ORDER =
            "GROUP BY u.id, u.full_name, u.email, u.birthday, u.created_at ORDER BY u.full_name";

    public List<UserSummary> findAll() throws SQLException {
        try (Connection con = Db.getConnection();
             PreparedStatement ps = con.prepareStatement(SELECT_WITH_WISHES + GROUP_ORDER);
             ResultSet rs = ps.executeQuery()) {
            return readRows(rs);
        }
    }

    /** Users whose name or email contains the text (case-insensitive). Blank text returns everyone. */
    public List<UserSummary> search(String text) throws SQLException {
        if (text == null || text.isBlank()) {
            return findAll();
        }
        String sql = SELECT_WITH_WISHES
                + "WHERE LOWER(u.full_name) LIKE ? ESCAPE '!' OR LOWER(u.email) LIKE ? ESCAPE '!' "
                + GROUP_ORDER;
        String pattern = "%" + escapeLike(text.trim().toLowerCase()) + "%";
        try (Connection con = Db.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, pattern);
            ps.setString(2, pattern);
            try (ResultSet rs = ps.executeQuery()) {
                return readRows(rs);
            }
        }
    }

    public int count() throws SQLException {
        try (Connection con = Db.getConnection();
             PreparedStatement ps = con.prepareStatement("SELECT COUNT(*) FROM users");
             ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getInt(1);
        }
    }

    private static String escapeLike(String text) {
        return text.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }

    private static List<UserSummary> readRows(ResultSet rs) throws SQLException {
        List<UserSummary> rows = new ArrayList<>();
        while (rs.next()) {
            Date birthday = rs.getDate("birthday");
            Timestamp created = rs.getTimestamp("created_at");
            rows.add(new UserSummary(
                    rs.getInt("id"),
                    rs.getString("full_name"),
                    rs.getString("email"),
                    birthday == null ? null : birthday.toLocalDate(),
                    created == null ? null : created.toLocalDateTime(),
                    rs.getInt("wish_count")));
        }
        return rows;
    }
}
