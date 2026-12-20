package com.iwish.server.handler;

import com.iwish.server.db.ChatFiles;
import com.iwish.server.db.FriendDAO;
import com.iwish.server.db.GiftChatDAO;
import com.iwish.server.db.UserDAO;
import com.iwish.server.model.ChatMessage;
import com.iwish.server.model.User;
import com.iwish.server.net.ClientHandler;
import com.iwish.server.net.Message;
import com.iwish.server.net.Protocol;
import com.iwish.server.net.RequestRouter;
import com.iwish.server.net.ServerContext;
import com.iwish.server.util.ServerLog;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * JOIN_GIFT_CHAT, GET_GIFT_CHAT and SEND_GIFT_CHAT (PROTOCOL.md, chats, screen C13): the secret
 * chat about one wish. Friends of the owner can join it. The owner always gets NOT_MEMBER and
 * is never sent anything from it.
 */
public class GiftChatHandler {

    private final GiftChatDAO giftChats = new GiftChatDAO();
    private final FriendDAO friends = new FriendDAO();
    private final UserDAO users = new UserDAO();
    private final ChatFiles chats = new ChatFiles();

    public void registerAll(RequestRouter router) {
        router.register(Protocol.JOIN_GIFT_CHAT, this::join);
        router.register(Protocol.GET_GIFT_CHAT, this::get);
        router.register(Protocol.SEND_GIFT_CHAT, this::send);
    }

    static class GiftChatData {
        Integer wishId;
        String text;
    }

    // ---------- JOIN_GIFT_CHAT ----------

    /** Joining again is fine: nothing changes and the reply is OK. */
    String join(Message request, ClientHandler client) throws Exception {
        int id = idOf(request);
        GiftChatData data = dataOf(request);
        int me = client.userId();
        GiftChatDAO.Plan plan = data == null || data.wishId == null ? null : giftChats.find(data.wishId);
        if (plan == null || plan.ownerId == me) {
            return Message.error(id, Protocol.NOT_MEMBER).toLine();
        }
        if (!Protocol.RELATION_FRIEND.equals(friends.getFriendshipStatus(me, plan.ownerId))) {
            return Message.error(id, Protocol.NOT_FRIENDS).toLine();
        }
        if (giftChats.join(plan.wishId, me)) {
            systemLine(plan.wishId, me, firstName(users.findById(me).getFullName()) + " joined the plan");
        }
        return Message.ok(id, null).toLine();
    }

    // ---------- GET_GIFT_CHAT ----------

    String get(Message request, ClientHandler client) throws Exception {
        int id = idOf(request);
        GiftChatData data = dataOf(request);
        List<User> members = membersFor(data, client.userId());
        GiftChatDAO.Plan plan = members == null ? null : giftChats.find(data.wishId);
        if (plan == null) {
            return Message.error(id, Protocol.NOT_MEMBER).toLine();
        }

        Map<String, Object> wish = new LinkedHashMap<>();
        wish.put("id", plan.wishId);
        wish.put("owner_name", plan.ownerName);
        wish.put("name", plan.itemName);
        wish.put("price", plan.price);
        wish.put("collected", plan.collected);
        wish.put("percent", percent(plan));
        wish.put("status", plan.status);

        List<Map<String, Object>> people = new ArrayList<>();
        for (User member : members) {
            Map<String, Object> one = new LinkedHashMap<>();
            one.put("id", member.getId());
            one.put("full_name", member.getFullName());
            one.put("avatar", member.getAvatar());
            people.add(one);
        }

        Map<String, Object> reply = new LinkedHashMap<>();
        reply.put("wish", wish);
        reply.put("members", people);
        reply.put("messages", chats.read(ChatFiles.gift(plan.wishId)));
        return Message.ok(id, reply).toLine();
    }

    // ---------- SEND_GIFT_CHAT ----------

    String send(Message request, ClientHandler client) throws Exception {
        int id = idOf(request);
        GiftChatData data = dataOf(request);
        int me = client.userId();
        List<User> members = membersFor(data, me);
        if (members == null) {
            return Message.error(id, Protocol.NOT_MEMBER).toLine();
        }
        String text = ChatHandler.clean(data.text);
        if (text == null) {
            Map<String, Object> field = new LinkedHashMap<>();
            field.put("field", "text");
            return Message.error(id, Protocol.INVALID_DATA, field).toLine();
        }

        ChatMessage saved = chats.append(ChatFiles.gift(data.wishId), me, text);
        String myName = members.stream().filter(m -> m.getId() == me).findFirst().orElseThrow().getFullName();
        push(members, data.wishId, me, myName, saved);

        Map<String, Object> reply = new LinkedHashMap<>();
        reply.put("time", saved.time);
        return Message.ok(id, reply).toLine();
    }

    // ---------- for the other handlers ----------

    /** The secret chats of this user for GET_CHATS, newest first, then the ones nobody wrote in. */
    List<Map<String, Object>> chatsOf(int userId) throws Exception {
        List<Map<String, Object>> withMessages = new ArrayList<>();
        List<Map<String, Object>> without = new ArrayList<>();
        // The message times are to the second, so the file time decides between two in the same second
        Map<Map<String, Object>, Long> written = new IdentityHashMap<>();
        for (GiftChatDAO.Plan plan : giftChats.plansOf(userId)) {
            Map<String, Object> chat = new LinkedHashMap<>();
            chat.put("wish_id", plan.wishId);
            chat.put("name", plan.itemName);
            chat.put("owner_name", plan.ownerName);
            ChatMessage last = chats.last(ChatFiles.gift(plan.wishId));
            if (last == null) {
                without.add(chat);
                continue;
            }
            User from = last.from == 0 ? null : users.findById(last.from);
            chat.put("last_from", last.from);
            chat.put("last_from_name", from == null ? null : from.getFullName());
            chat.put("last_text", last.text);
            chat.put("last_time", last.time);
            written.put(chat, chats.lastWritten(ChatFiles.gift(plan.wishId)));
            withMessages.add(chat);
        }
        withMessages.sort(Comparator.comparing((Map<String, Object> c) -> (LocalDateTime) c.get("last_time"))
                .thenComparing(written::get).reversed());
        withMessages.addAll(without);
        return withMessages;
    }

    /**
     * CONTRIBUTE calls this after the chip-in is saved: adds "Mona chipped in EGP 200, now 60%".
     * It never throws, so a problem with the chat can't fail the chip-in.
     */
    void chippedIn(int wishId, int userId, BigDecimal amount, int percent) {
        try {
            String money = amount.setScale(2, RoundingMode.HALF_UP).toPlainString().replace(".00", "");
            systemLine(wishId, 0, firstName(users.findById(userId).getFullName())
                    + " chipped in EGP " + money + ", now " + percent + "%");
        } catch (Exception e) {
            ServerLog.warn("No gift chat line for wish " + wishId + ": " + e.getMessage());
        }
    }

    // ---------- helpers ----------

    /** Saves a line from nobody (user id 0) and sends it to the members, except one. */
    private void systemLine(int wishId, int exceptUserId, String text) {
        try {
            ChatMessage saved = chats.append(ChatFiles.gift(wishId), 0, text);
            push(giftChats.members(wishId), wishId, exceptUserId, null, saved);
        } catch (Exception e) {
            ServerLog.warn("No gift chat line for wish " + wishId + ": " + e.getMessage());
        }
    }

    /** Live to the members who are signed in, except one. The others read it from the history later. */
    private void push(List<User> members, int wishId, int exceptUserId, String fromName, ChatMessage message) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("wish_id", wishId);
        data.put("from", message.from);
        data.put("from_name", fromName);
        data.put("text", message.text);
        data.put("time", message.time);
        for (User member : members) {
            if (member.getId() != exceptUserId) {
                ServerContext.service().push(member.getId(), Message.push(Protocol.GIFT_CHAT_MESSAGE, data));
            }
        }
    }

    /** The members of the chat when this user is one of them, or null. */
    private List<User> membersFor(GiftChatData data, int userId) throws Exception {
        if (data == null || data.wishId == null) {
            return null;
        }
        List<User> members = giftChats.members(data.wishId);
        return members.stream().anyMatch(m -> m.getId() == userId) ? members : null;
    }

    private static int percent(GiftChatDAO.Plan plan) {
        return plan.collected.multiply(BigDecimal.valueOf(100))
                .divide(plan.price, 0, RoundingMode.DOWN).intValue();
    }

    private static String firstName(String name) {
        int space = name.strip().indexOf(' ');
        return space > 0 ? name.strip().substring(0, space) : name.strip();
    }

    private static GiftChatData dataOf(Message request) {
        try {
            return request.getData(GiftChatData.class);
        } catch (RuntimeException e) {
            return null; // wish_id that is not a number
        }
    }

    private static int idOf(Message request) {
        return request.getId() == null ? 0 : request.getId();
    }
}
