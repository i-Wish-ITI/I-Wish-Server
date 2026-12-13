
package com.iwish.server.db;

import com.iwish.server.model.FriendRequest;
import com.iwish.server.model.User;
import com.iwish.server.net.Protocol;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class FriendDAO {

    // Sends a friend request
    public String sendRequest(int senderId, int receiverId)
            throws SQLException {

        if (senderId == receiverId) {
            return Protocol.INVALID_DATA;
        }

        try (Connection con = Db.connect()) {

            // Check whether both users exist
            String usersSql =
                    "SELECT COUNT(*) FROM users WHERE id IN (?, ?)";

            try (PreparedStatement ps = con.prepareStatement(usersSql)) {
                ps.setInt(1, senderId);
                ps.setInt(2, receiverId);

                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();

                    if (rs.getInt(1) != 2) {
                        return Protocol.INVALID_DATA;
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
                        return Protocol.ALREADY_FRIENDS;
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
                        return Protocol.ALREADY_PENDING;
                    }
                }
            }

            // Insert the request
            String insertSql =
                    "INSERT INTO friend_requests (sender_id, receiver_id) "
                  + "VALUES (?, ?)";

            try (PreparedStatement ps = con.prepareStatement(insertSql)) {
                ps.setInt(1, senderId);
                ps.setInt(2, receiverId);
                ps.executeUpdate();
            }

            return "SENT";
        }
    }
    
    
    
    public String acceptRequest(int requestId, int receiverId)
            throws SQLException {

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
                            return Protocol.REQUEST_NOT_FOUND;
                        }

                        senderId = rs.getInt("sender_id");

                        if (!"PENDING".equals(rs.getString("status"))) {
                            con.rollback();
                            return Protocol.REQUEST_NOT_PENDING;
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
                        return Protocol.REQUEST_NOT_PENDING;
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
                }

                con.commit();
                return "ACCEPTED";

            } catch (SQLException e) {
                con.rollback();
                throw e;
            }
        }
    }
    
    
    public String declineRequest(int requestId, int receiverId)
            throws SQLException {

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
                        return Protocol.REQUEST_NOT_PENDING;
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

                return Protocol.REQUEST_NOT_PENDING;
            }
        }
    }

    
    public String cancelRequest(int requestId, int senderId)
            throws SQLException {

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
                        return Protocol.REQUEST_NOT_PENDING;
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

                return Protocol.REQUEST_NOT_PENDING;
            }
        }
    }
    

    public String removeFriend(int userId, int friendId)
            throws SQLException {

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
                "SELECT u.id, u.full_name, u.email, u.avatar "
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
                    user.setEmail(rs.getString("email"));
                    user.setAvatar(rs.getString("avatar"));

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
    
    public List<User> searchPeople(int userId, String query) throws SQLException {

        List<User> users = new ArrayList<>();

        if (query == null || query.trim().length() < 2) {
            return users;
        }

        String sql =
                "SELECT u.id, u.full_name, u.email, u.avatar, "
              + "CASE "
              + "WHEN EXISTS ( "
              + "    SELECT 1 FROM friendships f "
              + "    WHERE f.user_a_id = CASE "
              + "        WHEN ? < u.id THEN ? ELSE u.id END "
              + "    AND f.user_b_id = CASE "
              + "        WHEN ? < u.id THEN u.id ELSE ? END "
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
              + "AND (LOWER(u.full_name) LIKE ? OR LOWER(u.email) LIKE ?) "
              + "ORDER BY u.full_name "
              + "FETCH FIRST 50 ROWS ONLY";

        try (Connection con = Db.connect();
             PreparedStatement ps = con.prepareStatement(sql)) {

            String searchPattern = "%" + query.trim().toLowerCase() + "%";

            ps.setInt(1, userId);
            ps.setInt(2, userId);
            ps.setInt(3, userId);
            ps.setInt(4, userId);
            ps.setInt(5, userId);
            ps.setInt(6, userId);
            ps.setInt(7, userId);
            ps.setString(8, searchPattern);
            ps.setString(9, searchPattern);

            try (ResultSet rs = ps.executeQuery()) {

                while (rs.next()) {

                    User user = new User();

                    user.setId(rs.getInt("id"));
                    user.setFullName(rs.getString("full_name"));
                    user.setEmail(rs.getString("email"));
                    user.setAvatar(rs.getString("avatar"));

                    users.add(user);
                }
            }
        }

        return users;
    }
}
