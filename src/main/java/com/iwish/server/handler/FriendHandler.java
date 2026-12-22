package com.iwish.server.handler;

import com.iwish.server.db.FriendDAO;
import com.iwish.server.db.NotificationDAO;
import com.iwish.server.db.UserDAO;
import com.iwish.server.model.FriendRequest;
import com.iwish.server.model.Notification;
import com.iwish.server.model.User;
import com.iwish.server.model.UserSearchResult;
import com.iwish.server.net.ClientHandler;
import com.iwish.server.net.Message;
import com.iwish.server.net.Protocol;
import com.iwish.server.net.RequestRouter;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class FriendHandler {

    private final FriendDAO friends = new FriendDAO();
    private final UserDAO users = new UserDAO();
    private final NotificationDAO notifications = new NotificationDAO();

    public void registerAll(RequestRouter router) {
        router.register(Protocol.SEARCH_USERS, this::searchUsers);
        router.register(Protocol.SEND_FRIEND_REQUEST, this::sendFriendRequest);
        router.register(Protocol.GET_REQUESTS, this::getRequests);
        router.register(Protocol.ACCEPT_REQUEST, this::acceptRequest);
        router.register(Protocol.DECLINE_REQUEST, this::declineRequest);
        router.register(Protocol.CANCEL_REQUEST, this::cancelRequest);
        router.register(Protocol.GET_FRIENDS, this::getFriends);
        router.register(Protocol.REMOVE_FRIEND, this::removeFriend);
    }

    static class FriendRequestData {
        String query;
        Integer toUserId;
        Integer requestId;
        Integer friendId;
    }

    String searchUsers(Message request, ClientHandler client) throws SQLException {
        int id = idOf(request);
        FriendRequestData data = request.getData(FriendRequestData.class);
        String query = data == null || data.query == null ? "" : data.query.strip();

        List<UserSearchResult> matches = friends.searchPeople(client.userId(), query);
        List<Map<String, Object>> list = new ArrayList<>();
        for (UserSearchResult r : matches) {
            User u = r.getUser();
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", u.getId());
            row.put("full_name", u.getFullName());
            row.put("email", u.getEmail());
            row.put("avatar", u.getAvatar());
            row.put("relation", r.getRelation());
            list.add(row);
        }

        Map<String, Object> ok = new LinkedHashMap<>();
        ok.put("users", list);
        return Message.ok(id, ok).toLine();
    }

    String sendFriendRequest(Message request, ClientHandler client) throws SQLException {
        int id = idOf(request);
        FriendRequestData data = request.getData(FriendRequestData.class);
        if (data == null || data.toUserId == null || data.toUserId <= 0) {
            return Message.error(id, Protocol.INVALID_DATA).toLine();
        }

        int senderId = client.userId();
        FriendDAO.SendResult res = friends.sendRequest(senderId, data.toUserId);
        if (!res.ok()) {
            return Message.error(id, res.code).toLine();
        }

        User sender = users.findById(senderId);
        String senderName = sender != null ? sender.getFullName() : "Someone";
        String msg = senderName + " sent you a friend request";

        int notifId = notifications.create(
                data.toUserId, Protocol.FRIEND_REQUEST, null, senderId,
                msg, null, null, null);

        Notification notif = new Notification(
                notifId, Protocol.FRIEND_REQUEST, msg, null,
                senderName, false, LocalDateTime.now());
        client.service().push(data.toUserId, Message.push(Protocol.NOTIFY, notif));

        Map<String, Object> ok = new LinkedHashMap<>();
        ok.put("request_id", res.requestId);
        return Message.ok(id, ok).toLine();
    }

    String getRequests(Message request, ClientHandler client) throws SQLException {
        int userId = client.userId();
        List<Map<String, Object>> received = toRequestRows(friends.getIncomingRequests(userId));
        List<Map<String, Object>> sent = toRequestRows(friends.getSentRequests(userId));

        Map<String, Object> ok = new LinkedHashMap<>();
        ok.put("received", received);
        ok.put("sent", sent);
        return Message.ok(idOf(request), ok).toLine();
    }

    String acceptRequest(Message request, ClientHandler client) throws SQLException {
        int id = idOf(request);
        FriendRequestData data = request.getData(FriendRequestData.class);
        if (data == null || data.requestId == null || data.requestId <= 0) {
            return Message.error(id, Protocol.INVALID_DATA).toLine();
        }

        int accepterId = client.userId();
        User originalSender = friends.acceptRequest(data.requestId, accepterId);
        if (originalSender == null) {
            return Message.error(id, Protocol.REQUEST_NOT_FOUND).toLine();
        }

        User accepter = users.findById(accepterId);
        String accepterName = accepter != null ? accepter.getFullName() : "Someone";
        String msg = accepterName + " accepted your friend request";

        int notifId = notifications.create(
                originalSender.getId(), Protocol.REQUEST_ACCEPTED, null, accepterId,
                msg, null, null, null);

        Notification notif = new Notification(
                notifId, Protocol.REQUEST_ACCEPTED, msg, null,
                accepterName, false, LocalDateTime.now());
        client.service().push(originalSender.getId(), Message.push(Protocol.NOTIFY, notif));

        Map<String, Object> friendObj = new LinkedHashMap<>();
        friendObj.put("id", originalSender.getId());
        friendObj.put("full_name", originalSender.getFullName());
        friendObj.put("avatar", originalSender.getAvatar());
        friendObj.put("online", originalSender.getShowOnline() == 1
                && client.service().isOnline(originalSender.getId()));

        Map<String, Object> ok = new LinkedHashMap<>();
        ok.put("friend", friendObj);
        return Message.ok(id, ok).toLine();
    }

    String declineRequest(Message request, ClientHandler client) throws SQLException {
        int id = idOf(request);
        FriendRequestData data = request.getData(FriendRequestData.class);
        if (data == null || data.requestId == null || data.requestId <= 0) {
            return Message.error(id, Protocol.INVALID_DATA).toLine();
        }

        String status = friends.declineRequest(data.requestId, client.userId());
        if (Protocol.REQUEST_NOT_FOUND.equals(status)) {
            return Message.error(id, Protocol.REQUEST_NOT_FOUND).toLine();
        }
        return Message.ok(id, null).toLine();
    }

    String cancelRequest(Message request, ClientHandler client) throws SQLException {
        int id = idOf(request);
        FriendRequestData data = request.getData(FriendRequestData.class);
        if (data == null || data.requestId == null || data.requestId <= 0) {
            return Message.error(id, Protocol.INVALID_DATA).toLine();
        }

        String status = friends.cancelRequest(data.requestId, client.userId());
        if (Protocol.REQUEST_NOT_FOUND.equals(status)) {
            return Message.error(id, Protocol.REQUEST_NOT_FOUND).toLine();
        }
        return Message.ok(id, null).toLine();
    }

    String getFriends(Message request, ClientHandler client) throws SQLException {
        List<User> list = friends.getFriends(client.userId());
        List<Map<String, Object>> rows = new ArrayList<>();
        for (User u : list) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", u.getId());
            row.put("full_name", u.getFullName());
            row.put("avatar", u.getAvatar());
            row.put("online", u.getShowOnline() == 1 && client.service().isOnline(u.getId()));
            row.put("birthday", u.getBirthday());
            rows.add(row);
        }

        Map<String, Object> ok = new LinkedHashMap<>();
        ok.put("friends", rows);
        return Message.ok(idOf(request), ok).toLine();
    }

    String removeFriend(Message request, ClientHandler client) throws SQLException {
        int id = idOf(request);
        FriendRequestData data = request.getData(FriendRequestData.class);
        if (data == null || data.friendId == null || data.friendId <= 0) {
            return Message.error(id, Protocol.INVALID_DATA).toLine();
        }

        int userId = client.userId();
        String status = friends.removeFriend(userId, data.friendId);
        if (Protocol.NOT_FRIENDS.equals(status)) {
            return Message.error(id, Protocol.NOT_FRIENDS).toLine();
        }

        client.service().push(data.friendId, Message.push(Protocol.FRIENDS_CHANGED, null));
        return Message.ok(id, null).toLine();
    }

    private static List<Map<String, Object>> toRequestRows(List<FriendRequest> items) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (FriendRequest r : items) {
            User u = r.getUser();
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("request_id", r.getRequestId());
            row.put("user_id", u.getId());
            row.put("full_name", u.getFullName());
            row.put("email", u.getEmail());
            row.put("avatar", u.getAvatar());
            rows.add(row);
        }
        return rows;
    }

    private static int idOf(Message request) {
        return request.getId() == null ? 0 : request.getId();
    }
}