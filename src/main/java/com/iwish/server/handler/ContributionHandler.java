package com.iwish.server.handler;

import com.iwish.server.db.ContributionDAO;
import com.iwish.server.db.FriendDAO;
import com.iwish.server.db.NotificationDAO;
import com.iwish.server.db.UserDAO;
import com.iwish.server.model.Notification;
import com.iwish.server.model.User;
import com.iwish.server.net.ClientHandler;
import com.iwish.server.net.Message;
import com.iwish.server.net.Protocol;
import com.iwish.server.net.RequestRouter;
import com.iwish.server.net.ServerContext;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * CONTRIBUTE, GET_COMPLETION, GET_NOTIFICATIONS and MARK_READ
 * (PROTOCOL.md: chip-in, the congratulations screen C15, and the alerts screen C14).
 *
 * <p>A friend chips in money toward someone else's wish. The check-and-write itself happens
 * inside {@link ContributionDAO#add}, in one transaction, so two friends chipping in at the
 * same moment cannot take the wish past its price.</p>
 *
 * <p>The notifications follow the kickoff rules: the other contributors hear about every
 * chip-in and once more when the goal is reached, and the wish owner hears nothing until the
 * end, when they get a single GIFT_READY with the buyers' names. Every notification is stored
 * first, so an offline user still finds it, and pushed straight after if that user is online.</p>
 */
public class ContributionHandler {

    /** Plays on the congratulations screen when the wish's notification carries no clip of its own. */
    private static final String DEFAULT_VIDEO_KEY = "wish-came-true.mp4";

    private final ContributionDAO contributions = new ContributionDAO();
    private final FriendDAO friends = new FriendDAO();
    private final NotificationDAO notifications = new NotificationDAO();
    private final UserDAO users = new UserDAO();
    private final GiftChatHandler giftChats = new GiftChatHandler();

    public void registerAll(RequestRouter router) {
        router.register(Protocol.CONTRIBUTE, this::contribute);
        router.register(Protocol.GET_COMPLETION, this::getCompletion);
        router.register(Protocol.GET_NOTIFICATIONS, this::getNotifications);
        router.register(Protocol.MARK_READ, this::markRead);
    }

    static class ContributeData {
        Integer wishId;
        BigDecimal amount;
    }

    static class CompletionData {
        Integer wishId;
    }

    static class MarkReadData {
        Integer notificationId;
        Boolean all;
    }

    // ---------- CONTRIBUTE ----------

    String contribute(Message request, ClientHandler client) throws SQLException {
        int id = idOf(request);
        ContributeData data;
        try {
            data = request.getData(ContributeData.class);
        } catch (RuntimeException e) {
            return invalid(id, "amount");
        }
        if (data == null || data.wishId == null || data.amount == null) {
            return invalid(id, "wish_id");
        }

        int ownerId = contributions.ownerOf(data.wishId);
        if (ownerId == 0) {
            return Message.error(id, Protocol.NOT_FOUND).toLine();
        }
        if (ownerId == client.userId()) {
            return Message.error(id, Protocol.IS_OWNER).toLine();
        }
        if (!Protocol.RELATION_FRIEND.equals(friends.getFriendshipStatus(client.userId(), ownerId))) {
            return Message.error(id, Protocol.NOT_FRIENDS).toLine();
        }

        ContributionDAO.ContributionResult result =
                contributions.add(data.wishId, client.userId(), data.amount);
        if (!result.ok) {
            return Message.error(id, codeOf(result.code), result.data).toLine();
        }

        // The chip-in is committed by now. Anything that goes wrong while telling people about
        // it must not fail this request: the client would retry the chip-in and the same person
        // would pay twice. The notification rows are already stored, so the alerts survive.
        try {
            notifyEveryone(ownerId, data, result, client);
        } catch (Exception e) {
            System.err.println("chip-in notifications failed for wish " + data.wishId
                    + ": " + e.getMessage());
        }
        giftChats.chippedIn(data.wishId, client.userId(), data.amount, result.percent);

        Map<String, Object> reply = new LinkedHashMap<>();
        reply.put("collected", result.collected);
        reply.put("percent", result.percent);
        reply.put("status", result.status);
        return Message.ok(id, reply).toLine();
    }

    // ---------- GET_COMPLETION ----------

    String getCompletion(Message request, ClientHandler client) throws SQLException {
        int id = idOf(request);
        CompletionData data;
        try {
            data = request.getData(CompletionData.class);
        } catch (RuntimeException e) {
            return invalid(id, "wish_id");
        }
        if (data == null || data.wishId == null) {
            return invalid(id, "wish_id");
        }

        ContributionDAO.Completion done = contributions.completionOf(data.wishId);
        if (done == null) {
            return Message.error(id, Protocol.NOT_FOUND).toLine();
        }
        if (done.ownerId != client.userId()) {
            return Message.error(id, Protocol.NOT_OWNER).toLine();
        }
        if (!"FUNDED".equals(done.status)) {
            return Message.error(id, Protocol.NOT_FUNDED).toLine();
        }

        Map<String, Object> item = new LinkedHashMap<>();
        item.put("name", done.itemName);
        item.put("description", done.itemDescription);
        item.put("image_path", done.imagePath);
        item.put("price", done.price);

        List<Map<String, Object>> contributors = new ArrayList<>();
        for (ContributionDAO.Contributor row : done.contributors) {
            Map<String, Object> one = new LinkedHashMap<>();
            one.put("full_name", row.fullName());
            one.put("amount", row.amount());
            contributors.add(one);
        }

        Map<String, Object> reply = new LinkedHashMap<>();
        reply.put("item", item);
        reply.put("contributors", contributors);
        // The clip is stored on the wish's GIFT_READY row; until one is uploaded there, the
        // bundled default plays, so the client always has something to play.
        String videoKey = notifications.giftReadyVideoKey(data.wishId, done.ownerId);
        reply.put("video_key", videoKey == null ? DEFAULT_VIDEO_KEY : videoKey);
        return Message.ok(id, reply).toLine();
    }

    // ---------- GET_NOTIFICATIONS and MARK_READ ----------

    String getNotifications(Message request, ClientHandler client) throws SQLException {
        int id = idOf(request);
        Map<String, Object> reply = new LinkedHashMap<>();
        reply.put("notifications", notifications.listForUser(client.userId()));
        return Message.ok(id, reply).toLine();
    }

    String markRead(Message request, ClientHandler client) throws SQLException {
        int id = idOf(request);
        MarkReadData data;
        try {
            data = request.getData(MarkReadData.class);
        } catch (RuntimeException e) {
            return invalid(id, "notification_id");
        }
        if (data == null) {
            return invalid(id, "notification_id");
        }
        if (Boolean.TRUE.equals(data.all)) {
            notifications.markAllRead(client.userId());
            return Message.ok(id, null).toLine();
        }
        if (data.notificationId == null) {
            return invalid(id, "notification_id");
        }
        notifications.markRead(data.notificationId, client.userId());
        return Message.ok(id, null).toLine();
    }

    // ---------- notifications ----------

    private void notifyEveryone(int ownerId, ContributeData data,
                                ContributionDAO.ContributionResult result,
                                ClientHandler client) throws SQLException {
        String name = fullNameOf(client.userId());
        String itemName = contributions.itemNameOf(data.wishId);
        BigDecimal price = result.collected.add(result.remaining);
        String progress = name + " chipped in " + money(data.amount)
                + (itemName.isEmpty() ? "" : " for " + itemName)
                + ". " + money(result.collected) + " of " + money(price) + " collected.";
        String complete = itemName.isEmpty()
                ? "The gift is complete."
                : "The gift is complete: " + itemName + ".";
        boolean funded = "FUNDED".equals(result.status);
        List<String> buyers = new ArrayList<>();

        for (int userId : contributions.contributorsOf(data.wishId)) {
            buyers.add(fullNameOf(userId));
            boolean payer = userId == client.userId();
            if (!payer) {
                // The person who just paid does not need telling about their own chip-in.
                notify(userId, Protocol.PROGRESS, data.wishId, client.userId(), name,
                        progress, data.amount, result.percent);
            }
            if (funded) {
                // Everyone who paid hears that the gift is complete, the one who finished it too.
                notify(userId, Protocol.GIFT_COMPLETE, data.wishId, client.userId(), name,
                        complete, null, 100);
            }
        }

        // The owner hears nothing along the way: one GIFT_READY at the end, with the buyers' names.
        if (funded) {
            notify(ownerId, Protocol.GIFT_READY, data.wishId, client.userId(), name,
                    String.join(", ", buyers) + " finished your wish. It is on its way.",
                    null, 100);
        }
    }

    /**
     * Stores the notification, then pushes it if that user is online. Offline users read it later.
     * One that fails is logged and skipped, so the others (the owner's GIFT_READY too) still go out.
     */
    private void notify(int userId, String type, Integer wishId, int fromUserId, String fromName,
                        String message, BigDecimal amount, Integer percent) {
        if (message.length() > 500) {
            message = message.substring(0, 497) + "..."; // the column is VARCHAR(500)
        }
        try {
            store(userId, type, wishId, fromUserId, fromName, message, amount, percent);
        } catch (SQLException | RuntimeException e) {
            System.err.println(type + " notice for user " + userId + " failed: " + e.getMessage());
        }
    }

    private void store(int userId, String type, Integer wishId, int fromUserId, String fromName,
                       String message, BigDecimal amount, Integer percent) throws SQLException {
        int notificationId = notifications.create(userId, type, wishId, fromUserId,
                message, amount, percent, null);
        Notification row = new Notification(notificationId, type, message, wishId,
                fromName, false, LocalDateTime.now());
        try {
            ServerContext.service().push(userId, Message.push(Protocol.NOTIFY, row));
        } catch (RuntimeException e) {
            // The row is stored already, so the user still finds it in Alerts when they open the app.
            System.err.println("push failed for user " + userId + ": " + e.getMessage());
        }
    }

    // ---------- helpers ----------

    // The DAO names its own failures; the wire speaks PROTOCOL.md.
    private static String codeOf(String daoCode) {
        if ("WISH_NOT_FOUND".equals(daoCode)) {
            return Protocol.NOT_FOUND;
        }
        return daoCode;
    }

    private String fullNameOf(int userId) throws SQLException {
        User user = users.findById(userId);
        return user == null ? "A friend" : user.getFullName();
    }

    // Amounts go into the notification text the user reads, so they carry the currency.
    private static String money(BigDecimal value) {
        String amount = value == null
                ? "0.00"
                : value.setScale(2, RoundingMode.HALF_UP).toPlainString();
        return amount + " EGP";
    }

    private static int idOf(Message request) {
        return request.getId() == null ? 0 : request.getId();
    }

    private static String invalid(int id, String field) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("field", field);
        return Message.error(id, Protocol.INVALID_DATA, data).toLine();
    }
}
