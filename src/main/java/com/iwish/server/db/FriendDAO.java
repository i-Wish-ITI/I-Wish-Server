
package com.iwish.server.db;

import com.iwish.server.model.FriendRequest;
import com.iwish.server.model.User;
import com.iwish.server.model.UserSearchResult;
import com.iwish.server.net.Protocol;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

public class FriendDAO {

    /** What sendRequest did: the new request id, or the error code to send back. */
    public static class SendResult {
        public final int requestId;
        public final String code;

        private SendResult(int requestId, String code) {
            this.requestId = requestId;
            this.code = code;
        }
        
        public boolean ok() {
            return code == null;
        }
    }

    public SendResult sendRequest(int senderId, int receiverId) throws SQLException {

        if (senderId == receiverId) {
            return new SendResult(0, Protocol.INVALID_DATA);
        }

        try (Connection con = Db.connect()) {
            con.setAutoCommit(false);
            
            try {
                // Check whether both users exist
                String usersSql =
                        "SELECT COUNT(*) FROM users WHERE id IN (?, ?)";

                try (PreparedStatement ps = con.prepareStatement(usersSql)) {
                    ps.setInt(1, senderId);
                    ps.setInt(2, receiverId);

                    try (ResultSet rs = ps.executeQuery()) {
                        rs.next();

                        if (rs.getInt(1) != 2) {
                            con.rollback();
                            return new SendResult(0, Protocol.INVALID_DATA);
                        }
                    }
                }

                // Check whether they are already friends
                String friendshipSql =
                        "SELECT 1 FROM friendships "
                      + "WHERE user_a_id = ? AND user_b_id = ?";

                try (PreparedStatement ps = con.prepareStatement(friendshipSql)) {
                    ps.setInt(1, Math.min(senderId, receiverId));
                    ps.setInt(2, Math.max(senderId, receiverId));

                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            con.rollback();
                            return new SendResult(0, Protocol.ALREADY_FRIENDS);
                        }
                    }
                }

                // Check whether either direction has a pending request
                String pendingSql =
                        "SELECT 1 FROM friend_requests "
                      + "WHERE ((sender_id = ? AND receiver_id = ?) "
                      + "OR (sender_id = ? AND receiver_id = ?)) "
                      + "AND status = 'PENDING'";

                try (PreparedStatement ps = con.prepareStatement(pendingSql)) {
                    ps.setInt(1, senderId);
                    ps.setInt(2, receiverId);
                    ps.setInt(3, receiverId);
                    ps.setInt(4, senderId);

                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            con.rollback();
                            return new SendResult(0, Protocol.ALREADY_PENDING);
                        }
                    }
                }

                // Insert the request and return generated id
                String insertSql =
                        "INSERT INTO friend_requests (sender_id, receiver_id) "
                      + "VALUES (?, ?)";

                int requestId;
                try (PreparedStatement ps = con.prepareStatement(insertSql, Statement.RETURN_GENERATED_KEYS)) {
                    ps.setInt(1, senderId);
                    ps.setInt(2, receiverId);
                    ps.executeUpdate();

                    try (ResultSet keys = ps.getGeneratedKeys()) {
                        if (!keys.next()) {
                            con.rollback();
                            throw new SQLException("Creating friend request failed, no ID obtained.");
                        }
                        requestId = keys.getInt(1);
                    }
                }

                con.commit();
                return new SendResult(requestId, null);

            } catch (SQLException e) {
                con.rollback();
                throw e;
            } finally {
                con.setAutoCommit(true);
            }
        }
    }

    public User acceptRequest(int requestId, int receiverId) throws SQLException {

        try (Connection con = Db.connect()) {
            con.setAutoCommit(false);
            
            try {
                // Find a request belonging to this receiver
                String selectSql =
                        "SELECT sender_id, status "
                      + "FROM friend_requests "
                      + "WHERE id = ? AND receiver_id = ?";

                int senderId;
                try (PreparedStatement ps = con.prepareStatement(selectSql)) {
                    ps.setInt(1, requestId);
                    ps.setInt(2, receiverId);

                    try (ResultSet rs = ps.executeQuery()) {

                        if (!rs.next()) {
                            con.rollback();
                            return null;
                        }

                        senderId = rs.getInt("sender_id");

                        if (!"PENDING".equals(rs.getString("status"))) {
                            con.rollback();
                            return null;
                        }
                    }
                }

                // Update only if the request is still pending
                String updateSql =
                        "UPDATE friend_requests "
                      + "SET status = 'ACCEPTED' "
                      + "WHERE id = ? AND receiver_id = ? "
                      + "AND status = 'PENDING'";

                try (PreparedStatement ps = con.prepareStatement(updateSql)) {
                    ps.setInt(1, requestId);
                    ps.setInt(2, receiverId);

                    if (ps.executeUpdate() != 1) {
                        con.rollback();
                        return null;
                    }
                }

                // Create friendship (smaller ID first)
                String insertSql =
                        "INSERT INTO friendships (user_a_id, user_b_id) "
                      + "VALUES (?, ?)";

                try (PreparedStatement ps = con.prepareStatement(insertSql)) {
                    ps.setInt(1, Math.min(senderId, receiverId));
                    ps.setInt(2, Math.max(senderId, receiverId));

                    ps.executeUpdate();
                } catch (SQLException e) {
                    if ("23505".equals(e.getSQLState())) {
                        con.rollback();
                        return null;
                    }
                    throw e;
                }

                // If they had also sent us a request, it is answered too, or it stays pending forever
                try (PreparedStatement ps = con.prepareStatement(
                        "UPDATE friend_requests SET status = 'ACCEPTED' "
                      + "WHERE sender_id = ? AND receiver_id = ? AND status = 'PENDING'")) {
                    ps.setInt(1, receiverId);
                    ps.setInt(2, senderId);
                    ps.executeUpdate();
                }

                // Load sender's User inside the same transaction
                String senderSql =
                        "SELECT id, full_name, email, password_hash, birthday, avatar, show_online, created_at "
                      + "FROM users WHERE id = ?";

                User sender = null;
                try (PreparedStatement ps = con.prepareStatement(senderSql)) {
                    ps.setInt(1, senderId);

                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            sender = new User();
                            sender.setId(rs.getInt("id"));
                            sender.setFullName(rs.getString("full_name"));
                            sender.setAvatar(rs.getString("avatar"));
                            sender.setShowOnline(rs.getInt("show_online"));
                        }
                    }
                }

                con.commit();
                return sender;

            } catch (SQLException e) {
                con.rollback();
                throw e;
            } finally {
                con.setAutoCommit(true);
            }
        }
    }

    public String declineRequest(int requestId, int receiverId) throws SQLException {

        try (Connection con = Db.connect()) {
            // Verify that this request belongs to the receiver
            String selectSql =
                    "SELECT status FROM friend_requests "
                  + "WHERE id = ? AND receiver_id = ?";

            try (PreparedStatement ps = con.prepareStatement(selectSql)) {
                ps.setInt(1, requestId);
                ps.setInt(2, receiverId);

                try (ResultSet rs = ps.executeQuery()) {

                    if (!rs.next()) {
                        return Protocol.REQUEST_NOT_FOUND;
                    }

                    if (!"PENDING".equals(rs.getString("status"))) {
                        return Protocol.REQUEST_NOT_FOUND;
                    }
                }
            }

            // Decline the request
            String updateSql =
                    "UPDATE friend_requests "
                  + "SET status = 'DECLINED' "
                  + "WHERE id = ? AND receiver_id = ? "
                  + "AND status = 'PENDING'";

            try (PreparedStatement ps = con.prepareStatement(updateSql)) {
                ps.setInt(1, requestId);
                ps.setInt(2, receiverId);

                if (ps.executeUpdate() == 1) {
                    return "DECLINED";
                }

                return Protocol.REQUEST_NOT_FOUND;
            }
        }
    }

    public String cancelRequest(int requestId, int senderId) throws SQLException {

        try (Connection con = Db.connect()) {
            // Verify that this request belongs to the sender
            String selectSql =
                    "SELECT status FROM friend_requests "
                  + "WHERE id = ? AND sender_id = ?";

            try (PreparedStatement ps = con.prepareStatement(selectSql)) {
                ps.setInt(1, requestId);
                ps.setInt(2, senderId);

                try (ResultSet rs = ps.executeQuery()) {

                    if (!rs.next()) {
                        return Protocol.REQUEST_NOT_FOUND;
                    }

                    if (!"PENDING".equals(rs.getString("status"))) {
                        return Protocol.REQUEST_NOT_FOUND;
                    }
                }
            }

            // Cancel the request
            String updateSql =
                    "UPDATE friend_requests "
                  + "SET status = 'CANCELLED' "
                  + "WHERE id = ? AND sender_id = ? "
                  + "AND status = 'PENDING'";

            try (PreparedStatement ps = con.prepareStatement(updateSql)) {
                ps.setInt(1, requestId);
                ps.setInt(2, senderId);

                if (ps.executeUpdate() == 1) {
                    return "CANCELLED";
                }

                return Protocol.REQUEST_NOT_FOUND;
            }
        }
    }

    public String removeFriend(int userId, int friendId) throws SQLException {

        if (userId == friendId) {
            return Protocol.NOT_FRIENDS;
        }

        String sql =
                "DELETE FROM friendships "
              + "WHERE user_a_id = ? AND user_b_id = ?";

        try (Connection con = Db.connect();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setInt(1, Math.min(userId, friendId));
            ps.setInt(2, Math.max(userId, friendId));

            if (ps.executeUpdate() == 1) {
                return "REMOVED";
            }

            return Protocol.NOT_FRIENDS;
        }
    }

    public String getFriendshipStatus(int userId, int otherUserId) throws SQLException {

        if (userId == otherUserId) {
            return Protocol.RELATION_NONE;
        }

        try (Connection con = Db.connect()) {
            // 1. Check friendship
            String friendshipSql =
                    "SELECT 1 FROM friendships "
                  + "WHERE user_a_id = ? AND user_b_id = ?";

            try (PreparedStatement ps = con.prepareStatement(friendshipSql)) {
                ps.setInt(1, Math.min(userId, otherUserId));
                ps.setInt(2, Math.max(userId, otherUserId));

                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return Protocol.RELATION_FRIEND;
                    }
                }
            }

            // 2. Check whether the current user sent a request
            String sentSql =
                    "SELECT 1 FROM friend_requests "
                  + "WHERE sender_id = ? AND receiver_id = ? "
                  + "AND status = 'PENDING'";

            try (PreparedStatement ps = con.prepareStatement(sentSql)) {
                ps.setInt(1, userId);
                ps.setInt(2, otherUserId);

                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return Protocol.RELATION_PENDING_SENT;
                    }
                }
            }

            // 3. Check whether the other user sent a request
            String receivedSql =
                    "SELECT 1 FROM friend_requests "
                  + "WHERE sender_id = ? AND receiver_id = ? "
                  + "AND status = 'PENDING'";

            try (PreparedStatement ps = con.prepareStatement(receivedSql)) {
                ps.setInt(1, otherUserId);
                ps.setInt(2, userId);

                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return Protocol.RELATION_PENDING_RECEIVED;
                    }
                }
            }
            return Protocol.RELATION_NONE;
        }
    }

    public List<User> getFriends(int userId) throws SQLException {
        List<User> friends = new ArrayList<>();
        
        String sql =
                "SELECT u.id, u.full_name, u.avatar, u.show_online, u.birthday "
              + "FROM users u "
              + "JOIN friendships f "
              + "ON (u.id = f.user_a_id AND f.user_b_id = ?) "
              + "OR (u.id = f.user_b_id AND f.user_a_id = ?) "
              + "ORDER BY u.full_name";

        try (Connection con = Db.connect();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setInt(1, userId);
            ps.setInt(2, userId);

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    User user = new User();

                    user.setId(rs.getInt("id"));
                    user.setFullName(rs.getString("full_name"));
                    user.setAvatar(rs.getString("avatar"));
                    user.setShowOnline(rs.getInt("show_online"));
                    Date birthday = rs.getDate("birthday");
                    user.setBirthday(birthday == null ? null : birthday.toLocalDate());

                    friends.add(user);
                }
            }
        }

        return friends;
    }

    public List<FriendRequest> getIncomingRequests(int userId) throws SQLException {

        List<FriendRequest> requests = new ArrayList<>();

        String sql =
                "SELECT fr.id AS request_id, fr.status, fr.created_at, "
              + "u.id, u.full_name, u.email, u.avatar "
              + "FROM friend_requests fr "
              + "JOIN users u ON fr.sender_id = u.id "
              + "WHERE fr.receiver_id = ? AND fr.status = 'PENDING' "
              + "ORDER BY fr.created_at DESC";

        try (Connection con = Db.connect();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setInt(1, userId);

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    User user = new User();

                    user.setId(rs.getInt("id"));
                    user.setFullName(rs.getString("full_name"));
                    user.setEmail(rs.getString("email"));
                    user.setAvatar(rs.getString("avatar"));

                    FriendRequest request = new FriendRequest();

                    request.setRequestId(rs.getInt("request_id"));
                    request.setUser(user);
                    request.setStatus(rs.getString("status"));
                    request.setCreatedAt(
                            rs.getTimestamp("created_at").toLocalDateTime()
                    );

                    requests.add(request);
                }
            }
        }

        return requests;
    }

    public List<FriendRequest> getSentRequests(int userId) throws SQLException {
        List<FriendRequest> requests = new ArrayList<>();

        String sql =
                "SELECT fr.id AS request_id, fr.status, fr.created_at, "
              + "u.id, u.full_name, u.email, u.avatar "
              + "FROM friend_requests fr "
              + "JOIN users u ON fr.receiver_id = u.id "
              + "WHERE fr.sender_id = ? AND fr.status = 'PENDING' "
              + "ORDER BY fr.created_at DESC";

        try (Connection con = Db.connect();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setInt(1, userId);

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    User user = new User();

                    user.setId(rs.getInt("id"));
                    user.setFullName(rs.getString("full_name"));
                    user.setEmail(rs.getString("email"));
                    user.setAvatar(rs.getString("avatar"));

                    FriendRequest request = new FriendRequest();

                    request.setRequestId(rs.getInt("request_id"));
                    request.setUser(user);
                    request.setStatus(rs.getString("status"));
                    request.setCreatedAt(
                            rs.getTimestamp("created_at").toLocalDateTime()
                    );

                    requests.add(request);
                }
            }
        }

        return requests;
    }

    public List<UserSearchResult> searchPeople(int userId, String query) throws SQLException {

        List<UserSearchResult> users = new ArrayList<>();

        if (query == null || query.trim().length() < 2) {
            return users;
        }

        String sql =
                "SELECT u.id, u.full_name, u.email, u.avatar, u.show_online, "
              + "CASE "
              + "WHEN EXISTS ( "
              + "    SELECT 1 FROM friendships f "
              + "    WHERE (f.user_a_id = ? AND f.user_b_id = u.id) "
              + "       OR (f.user_a_id = u.id AND f.user_b_id = ?) "
              + ") THEN 'FRIEND' "
              + "WHEN EXISTS ( "
              + "    SELECT 1 FROM friend_requests fr "
              + "    WHERE fr.sender_id = ? AND fr.receiver_id = u.id "
              + "    AND fr.status = 'PENDING' "
              + ") THEN 'PENDING_SENT' "
              + "WHEN EXISTS ( "
              + "    SELECT 1 FROM friend_requests fr "
              + "    WHERE fr.sender_id = u.id AND fr.receiver_id = ? "
              + "    AND fr.status = 'PENDING' "
              + ") THEN 'PENDING_RECEIVED' "
              + "ELSE 'NONE' "
              + "END AS relation "
              + "FROM users u "
              + "WHERE u.id <> ? "
              + "AND (LOWER(u.full_name) LIKE ? ESCAPE '!' OR LOWER(u.email) LIKE ? ESCAPE '!') "
              + "ORDER BY u.full_name "
              + "FETCH FIRST 50 ROWS ONLY";

        try (Connection con = Db.connect();
             PreparedStatement ps = con.prepareStatement(sql)) {

            String searchPattern = likePattern(query);

            ps.setInt(1, userId);
            ps.setInt(2, userId);
            ps.setInt(3, userId);
            ps.setInt(4, userId);
            ps.setInt(5, userId);
            ps.setString(6, searchPattern);
            ps.setString(7, searchPattern);

            try (ResultSet rs = ps.executeQuery()) {

                while (rs.next()) {

                    User user = new User();

                    user.setId(rs.getInt("id"));
                    user.setFullName(rs.getString("full_name"));
                    user.setEmail(rs.getString("email"));
                    user.setAvatar(rs.getString("avatar"));
                    user.setShowOnline(rs.getInt("show_online"));

                    UserSearchResult result = new UserSearchResult();
                    result.setUser(user);
                    result.setRelation(rs.getString("relation"));

                    users.add(result);
                }
            }
        }

        return users;
    }
    
    
    private static String likePattern(String text) {
        String safe = text.trim().toLowerCase()
                .replace("!", "!!").replace("%", "!%").replace("_", "!_");
        return "%" + safe + "%";
    }
}
