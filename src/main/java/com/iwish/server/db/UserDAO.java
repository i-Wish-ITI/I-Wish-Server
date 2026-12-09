package com.iwish.server.db;

import com.iwish.server.model.User;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Everything about the users table. Emails are always saved in lower case,
 * so "Sara@Mail.com" and "sara@mail.com" are the same account.
 */
public class UserDAO {

    private static final String COLUMNS =
            "id, full_name, email, password_hash, birthday, avatar, show_online";

    // Returns the new user's id. Throws SQLException with state 23505 if the email is taken.
    public int create(String fullName, String email, String password,
                      LocalDate birthday, String avatar) throws SQLException {
        String sql = "INSERT INTO users (full_name, email, password_hash, birthday, avatar) "
                   + "VALUES (?, ?, ?, ?, ?)";
        try (Connection con = Db.connect();
             PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, fullName.trim());
            ps.setString(2, normalize(email));
            ps.setString(3, PasswordHasher.hash(password));
            if (birthday == null) {
                ps.setNull(4, Types.DATE);
            } else {
                ps.setDate(4, Date.valueOf(birthday));
            }
            ps.setString(5, avatar);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                return keys.getInt(1);
            }
        }
    }

    public boolean emailExists(String email) throws SQLException {
        return findByEmail(email) != null;
    }

    public User findByEmail(String email) throws SQLException {
        String sql = "SELECT " + COLUMNS + " FROM users WHERE email = ?";
        try (Connection con = Db.connect();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, normalize(email));
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? read(rs) : null;
            }
        }
    }

    public User findById(int id) throws SQLException {
        String sql = "SELECT " + COLUMNS + " FROM users WHERE id = ?";
        try (Connection con = Db.connect();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? read(rs) : null;
            }
        }
    }

    // Returns the user if the email and password are right, otherwise null
    public User checkLogin(String email, String password) throws SQLException {
        User user = findByEmail(email);
        if (user == null || !PasswordHasher.matches(password, user.getPasswordHash())) {
            return null;
        }
        return user;
    }

    // Name or email contains the query, never the person searching
    public List<User> search(String query, int myId) throws SQLException {
        String sql = "SELECT " + COLUMNS + " FROM users "
                   + "WHERE id <> ? AND (LOWER(full_name) LIKE ? OR email LIKE ?) "
                   + "ORDER BY full_name FETCH FIRST 20 ROWS ONLY";
        String pattern = "%" + query.trim().toLowerCase() + "%";
        List<User> users = new ArrayList<>();
        try (Connection con = Db.connect();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, myId);
            ps.setString(2, pattern);
            ps.setString(3, pattern);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    users.add(read(rs));
                }
            }
        }
        return users;
    }

    public void updateProfile(int id, String fullName, LocalDate birthday,
                              String avatar, boolean showOnline) throws SQLException {
        String sql = "UPDATE users SET full_name = ?, birthday = ?, avatar = ?, show_online = ? "
                   + "WHERE id = ?";
        try (Connection con = Db.connect();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, fullName.trim());
            if (birthday == null) {
                ps.setNull(2, Types.DATE);
            } else {
                ps.setDate(2, Date.valueOf(birthday));
            }
            ps.setString(3, avatar);
            ps.setInt(4, showOnline ? 1 : 0);
            ps.setInt(5, id);
            ps.executeUpdate();
        }
    }

    public void changePassword(int id, String newPassword) throws SQLException {
        String sql = "UPDATE users SET password_hash = ? WHERE id = ?";
        try (Connection con = Db.connect();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, PasswordHasher.hash(newPassword));
            ps.setInt(2, id);
            ps.executeUpdate();
        }
    }

    private User read(ResultSet rs) throws SQLException {
        Date birthday = rs.getDate("birthday");
        return new User(
                rs.getInt("id"),
                rs.getString("full_name"),
                rs.getString("email"),
                rs.getString("password_hash"),
                birthday == null ? null : birthday.toLocalDate(),
                rs.getString("avatar"),
                rs.getInt("show_online") == 1);
    }

    private static String normalize(String email) {
        return email.trim().toLowerCase();
    }
}
