
package com.iwish.server.handler;

import com.iwish.server.db.ContributionDAO;
import com.iwish.server.db.FriendDAO;
import com.iwish.server.db.NotificationDAO;
import com.iwish.server.db.UserDAO;
import com.iwish.server.db.WishDAO;
import com.iwish.server.model.Notification;
import com.iwish.server.model.User;
import com.iwish.server.model.WishItem;
import com.iwish.server.net.ClientHandler;
import com.iwish.server.net.Message;
import com.iwish.server.net.Protocol;
import com.iwish.server.net.RequestRouter;
import com.iwish.server.net.ServerContext;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class WishHandler {

    private final WishDAO wishes = new WishDAO();
    private final FriendDAO friends = new FriendDAO();
    private final ContributionDAO contributions = new ContributionDAO();
    private final NotificationDAO notifications = new NotificationDAO();
    private final UserDAO users = new UserDAO();

    public void registerAll(RequestRouter router) {
        router.register(Protocol.ADD_WISH, this::addWish);
        router.register(Protocol.UPDATE_WISH, this::updateWish);
        router.register(Protocol.DELETE_WISH, this::deleteWish);
        router.register(Protocol.GET_MY_WISHES, this::getMyWishes);
        router.register(Protocol.GET_FRIEND_WISHES, this::getFriendWishes);
        router.register(Protocol.GET_FEED, this::getFeed);
    }

    private static class AddWishData {
        Integer catalogItemId;
        BigDecimal price;
        String note;
    }

    private static class UpdateWishData {
        Integer wishId;
        BigDecimal price;
        String note;
    }

    private static class WishIdData {
        Integer wishId;
    }

    private static class FriendWishesData {
        Integer friendId;
    }

    private String addWish(Message request, ClientHandler client)
            throws SQLException {

        int requestId = idOf(request);

        AddWishData data;

        try {
            data = request.getData(AddWishData.class);
        } catch (RuntimeException e) {
            return invalid(requestId, "catalog_item_id");
        }

        if (data == null || data.catalogItemId == null
                || data.price == null) {
            return invalid(requestId, "catalog_item_id");
        }

        if (data.catalogItemId <= 0) {
            return invalid(requestId, "catalog_item_id");
        }

        int ownerId = client.userId();

        WishDAO.WishMutationResult result = wishes.addWish(
                ownerId,
                data.catalogItemId,
                data.price,
                data.note
        );

        if (!result.ok) {
            return Message.error(requestId, result.code).toLine();
        }

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("wishId", result.wishId);

        return Message.ok(requestId, response).toLine();
    }

    private String updateWish(Message request, ClientHandler client)
            throws SQLException {

        int requestId = idOf(request);

        UpdateWishData data;

        try {
            data = request.getData(UpdateWishData.class);
        } catch (RuntimeException e) {
            return invalid(requestId, "wish_id");
        }

        if (data == null || data.wishId == null || data.price == null) {
            return invalid(requestId, "wish_id");
        }

        if (data.wishId <= 0) {
            return invalid(requestId, "wish_id");
        }

        WishDAO.WishMutationResult result = wishes.updateWish(
                data.wishId,
                client.userId(),
                data.price,
                data.note
        );

        if (!result.ok) {
            return Message.error(
                    requestId,
                    result.code,
                    result.data
            ).toLine();
        }
        
        Object oldPrice = result.data.get("old_price");
        Object newPrice = result.data.get("new_price");

        if (oldPrice instanceof BigDecimal oldValue
                && newPrice instanceof BigDecimal newValue
                && oldValue.compareTo(newValue) != 0) {

            try {
                notifyContributorsOfPriceChange(
                        data.wishId,
                        client.userId(),
                        oldValue,
                        newValue
                );
            } catch (Exception e) {
                System.err.println("Price-change notification failed for wish "
                        + data.wishId + ": " + e.getMessage());
            }
        }

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("wishId", result.wishId);
        response.putAll(result.data);

        return Message.ok(requestId, response).toLine();
    }

    private String deleteWish(Message request, ClientHandler client)
            throws SQLException {

        int requestId = idOf(request);

        WishIdData data;

        try {
            data = request.getData(WishIdData.class);
        } catch (RuntimeException e) {
            return invalid(requestId, "wish_id");
        }

        if (data == null || data.wishId == null || data.wishId <= 0) {
            return invalid(requestId, "wish_id");
        }

        WishDAO.WishMutationResult result = wishes.deleteWish(
                data.wishId,
                client.userId()
        );

        if (!result.ok) {
            return Message.error(
                    requestId,
                    result.code,
                    result.data
            ).toLine();
        }

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("wishId", result.wishId);
        response.put("deleted", true);

        return Message.ok(requestId, response).toLine();
    }

    private String getMyWishes(Message request, ClientHandler client)
            throws SQLException {

        int requestId = idOf(request);

        List<WishItem> myWishes = wishes.getMyWishes(client.userId());

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("wishes", myWishes);

        return Message.ok(requestId, response).toLine();
    }

    private String getFriendWishes(Message request, ClientHandler client)
            throws SQLException {

        int requestId = idOf(request);

        FriendWishesData data;

        try {
            data = request.getData(FriendWishesData.class);
        } catch (RuntimeException e) {
            return invalid(requestId, "friend_id");
        }

        if (data == null || data.friendId == null || data.friendId <= 0) {
            return invalid(requestId, "friend_id");
        }

        int currentUserId = client.userId();
        int friendId = data.friendId;

        if (currentUserId == friendId) {
            return Message.error(requestId, Protocol.INVALID_DATA).toLine();
        }

        String relation = friends.getFriendshipStatus(
                currentUserId,
                friendId
        );

        if (!Protocol.RELATION_FRIEND.equals(relation)) {
            return Message.error(requestId, Protocol.NOT_FRIENDS).toLine();
        }

        List<WishItem> friendWishes = wishes.getFriendWishes(friendId);

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("friendId", friendId);
        response.put("wishes", friendWishes);

        return Message.ok(requestId, response).toLine();
    }
    
    private String getFeed(Message request, ClientHandler client) throws SQLException {

        int id = idOf(request);

        List<WishItem> feed = wishes.getFeed(client.userId());

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("wishes", feed);

        return Message.ok(id, response).toLine();
    }
    
    private void notifyContributorsOfPriceChange(
        int wishId,
        int ownerId,
        BigDecimal oldPrice,
        BigDecimal newPrice
    ) throws SQLException {

        User owner = users.findById(ownerId);
        String ownerName = owner == null ? "Your friend" : owner.getFullName();

        String message = ownerName + " changed the wish price from "
                + oldPrice.toPlainString() + " EGP to "
                + newPrice.toPlainString() + " EGP.";

        for (int contributorId : contributions.contributorsOf(wishId)) {

            int notificationId = notifications.create(
                    contributorId,
                    Protocol.PRICE_CHANGED,
                    wishId,
                    ownerId,
                    message,
                    null,
                    null,
                    null
            );

            Notification notification = new Notification(
                    notificationId,
                    Protocol.PRICE_CHANGED,
                    message,
                    wishId,
                    ownerName,
                    false,
                    LocalDateTime.now()
            );

            try {
                ServerContext.service().push(
                        contributorId,
                        Message.push(Protocol.NOTIFY, notification)
                );
            } catch (RuntimeException e) {
                System.err.println("Could not push price notification to user "
                        + contributorId + ": " + e.getMessage());
            }
        }
    }

    private static int idOf(Message request) {
        return request.getId() == null ? 0 : request.getId();
    }

    private static String invalid(int requestId, String field) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("field", field);

        return Message.error(
                requestId,
                Protocol.INVALID_DATA,
                data
        ).toLine();
    }
}
