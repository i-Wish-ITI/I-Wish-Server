package com.iwish.server.handler;

import com.iwish.server.db.FriendDAO;
import com.iwish.server.db.NotificationDAO;
import com.iwish.server.db.UserDAO;
import com.iwish.server.model.Notification;
import com.iwish.server.model.User;
import com.iwish.server.net.ClientHandler;
import com.iwish.server.net.Message;
import com.iwish.server.net.Protocol;
import com.iwish.server.net.RequestRouter;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

public class FriendHandler {

    private final FriendDAO friends = new FriendDAO();
    private final UserDAO users = new UserDAO();
    private final NotificationDAO notifications = new NotificationDAO();

    public void registerAll(RequestRouter router) {
        router.register(Protocol.SEND_FRIEND_REQUEST, this::sendFriendRequest);
        router.register(Protocol.ACCEPT_REQUEST, this::acceptRequest);
        router.register(Protocol.REMOVE_FRIEND, this::removeFriend);
    }

    static class FriendRequestData {
        Integer toUserId;
        Integer requestId;
        Integer friendId;
    }

    // Push FRIEND_REQUEST to online receiver; store notice for offline (and online) receiver
    String sendFriendRequest(Message request, ClientHandler client) throws SQLException {
        int id = idOf(request);
        FriendRequestData data = request.getData(FriendRequestData.class);
        if (data == null || data.toUserId == null || data.toUserId <= 0) {
            return Message.error(id, Protocol.INVALID_DATA).toLine();
        }

        int senderId = client.userId();
        FriendDAO.SendResult res = friends.sendRequest(senderId, data.toUserId);
        if (res.code != null) {
            return Message.error(id, res.code).toLine();
        }

        User sender = users.findById(senderId);
        String senderName = sender != null ? sender.getFullName() : "Someone";
        String msg = senderName + " sent you a friend request";

        int notifId = notifications.create(
                data.toUserId, Protocol.NOTIF_FRIEND_REQUEST, null, senderId,
                msg, null, null, null);

        Notification notif = new Notification(
                notifId, Protocol.NOTIF_FRIEND_REQUEST, msg, null,
                senderName, false, LocalDateTime.now());
        client.service().push(data.toUserId, Message.push(Protocol.NOTIFY, notif));

        Map<String, Object> ok = new LinkedHashMap<>();
        ok.put("request_id", res.requestId);
        return Message.ok(id, ok).toLine();
    }

    // Push REQUEST_ACCEPTED to online original sender; store notice for offline (and online) sender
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
                originalSender.getId(), Protocol.NOTIF_REQUEST_ACCEPTED, null, accepterId,
                msg, null, null, null);

        Notification notif = new Notification(
                notifId, Protocol.NOTIF_REQUEST_ACCEPTED, msg, null,
                accepterName, false, LocalDateTime.now());
        client.service().push(originalSender.getId(), Message.push(Protocol.NOTIFY, notif));

        Map<String, Object> friendObj = new LinkedHashMap<>();
        friendObj.put("id", originalSender.getId());
        friendObj.put("full_name", originalSender.getFullName());
        friendObj.put("avatar", originalSender.getAvatar());
        friendObj.put("online", client.service().isOnline(originalSender.getId()));

        Map<String, Object> ok = new LinkedHashMap<>();
        ok.put("friend", friendObj);
        return Message.ok(id, ok).toLine();
    }

    // Removing a friend deletes the friendship row (hiding wishes both ways) and notifies if online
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

    private static int idOf(Message request) {
        return request.getId() == null ? 0 : request.getId();
    }
}