package com.iwish.server.handler;

import com.iwish.server.db.FriendDAO;
import com.iwish.server.db.WishDAO;
import com.iwish.server.model.WishItem;
import com.iwish.server.net.ClientHandler;
import com.iwish.server.net.Message;
import com.iwish.server.net.Protocol;
import com.iwish.server.net.RequestRouter;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class WishHandler {

    private final WishDAO wishes = new WishDAO();
    private final FriendDAO friends = new FriendDAO();

    public void registerAll(RequestRouter router) {
        router.register(Protocol.GET_MY_WISHES, this::getMyWishes);
        router.register(Protocol.GET_FRIEND_WISHES, this::getFriendWishes);
    }

    static class FriendWishesData {
        Integer friendId;
    }

    String getMyWishes(Message request, ClientHandler client) throws SQLException {
        List<WishItem> items = wishes.getMyWishes(client.userId());
        Map<String, Object> ok = new LinkedHashMap<>();
        ok.put("items", items);
        return Message.ok(idOf(request), ok).toLine();
    }

    String getFriendWishes(Message request, ClientHandler client) throws SQLException {
        int id = idOf(request);
        FriendWishesData data = request.getData(FriendWishesData.class);
        if (data == null || data.friendId == null || data.friendId <= 0) {
            return Message.error(id, Protocol.INVALID_DATA).toLine();
        }

        int requesterId = client.userId();
        if (!Protocol.RELATION_FRIEND.equals(friends.getFriendshipStatus(requesterId, data.friendId))) {
            return Message.error(id, Protocol.NOT_FRIENDS).toLine();
        }

        List<WishItem> items = wishes.getFriendWishes(data.friendId);
        Map<String, Object> ok = new LinkedHashMap<>();
        ok.put("items", items);
        return Message.ok(id, ok).toLine();
    }

    private static int idOf(Message request) {
        return request.getId() == null ? 0 : request.getId();
    }
}