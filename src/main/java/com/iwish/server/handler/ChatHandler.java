package com.iwish.server.handler;

import com.iwish.server.db.ChatFiles;
import com.iwish.server.db.FriendDAO;
import com.iwish.server.db.UserDAO;
import com.iwish.server.model.ChatMessage;
import com.iwish.server.model.User;
import com.iwish.server.net.ClientHandler;
import com.iwish.server.net.Message;
import com.iwish.server.net.Protocol;
import com.iwish.server.net.RequestRouter;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * GET_CHATS, GET_CHAT_HISTORY and SEND_CHAT (PROTOCOL.md, chats, screen C12): the 1-to-1 chat
 * between two friends. The history comes from the chat file every time; the client keeps nothing.
 */
public class ChatHandler {

    static final int MAX_TEXT = 500;

    private final FriendDAO friends = new FriendDAO();
    private final UserDAO users = new UserDAO();
    private final ChatFiles chats = new ChatFiles();
    private final GiftChatHandler giftChats = new GiftChatHandler();

    public void registerAll(RequestRouter router) {
        router.register(Protocol.GET_CHATS, this::getChats);
        router.register(Protocol.GET_CHAT_HISTORY, this::getHistory);
        router.register(Protocol.SEND_CHAT, this::send);
    }

    static class ChatData {
        Integer friendId;
        String text;
    }

    // ---------- GET_CHATS ----------

    /** Every friend with the last message of your chat, newest chat first, then friends you never wrote to.
     *  The secret gift chats you are in come next to them, for the same list on screen. */
    String getChats(Message request, ClientHandler client) throws Exception {
        int me = client.userId();
        List<Map<String, Object>> withMessages = new ArrayList<>();
        List<Map<String, Object>> without = new ArrayList<>();
        // Sort key per chat: the message time, then when the file was written for two in the same second
        Map<Map<String, Object>, Long> written = new IdentityHashMap<>();
        for (User friend : friends.getFriends(me)) {
            Map<String, Object> chat = new LinkedHashMap<>();
            chat.put("friend_id", friend.getId());
            chat.put("full_name", friend.getFullName());
            chat.put("avatar", friend.getAvatar());
            // Hidden when the friend turned "show when I'm online" off (C16)
            chat.put("online", friend.getShowOnline() == 1 && client.isOnline(friend.getId()));
            ChatMessage last = chats.last(ChatFiles.oneToOne(me, friend.getId()));
            if (last != null) {
                chat.put("last_from", last.from);
                chat.put("last_text", last.text);
                chat.put("last_time", last.time);
                written.put(chat, chats.lastWritten(ChatFiles.oneToOne(me, friend.getId())));
                withMessages.add(chat);
            } else {
                without.add(chat);
            }
        }
        withMessages.sort(Comparator.comparing((Map<String, Object> c) -> (LocalDateTime) c.get("last_time"))
                .thenComparing(written::get).reversed());
        withMessages.addAll(without); // already sorted by name by getFriends
        Map<String, Object> reply = new LinkedHashMap<>();
        reply.put("chats", withMessages);
        reply.put("gift_chats", giftChats.chatsOf(me));
        return Message.ok(idOf(request), reply).toLine();
    }

    // ---------- GET_CHAT_HISTORY ----------

    String getHistory(Message request, ClientHandler client) throws Exception {
        int id = idOf(request);
        ChatData data = dataOf(request);
        int me = client.userId();
        if (data == null || data.friendId == null || !areFriends(me, data.friendId)) {
            return Message.error(id, Protocol.NOT_FRIENDS).toLine();
        }
        Map<String, Object> reply = new LinkedHashMap<>();
        reply.put("messages", chats.read(ChatFiles.oneToOne(me, data.friendId)));
        return Message.ok(id, reply).toLine();
    }

    // ---------- SEND_CHAT ----------

    String send(Message request, ClientHandler client) throws Exception {
        int id = idOf(request);
        ChatData data = dataOf(request);
        int me = client.userId();
        if (data == null || data.friendId == null || !areFriends(me, data.friendId)) {
            return Message.error(id, Protocol.NOT_FRIENDS).toLine();
        }
        String text = clean(data.text);
        if (text == null) {
            Map<String, Object> field = new LinkedHashMap<>();
            field.put("field", "text");
            return Message.error(id, Protocol.INVALID_DATA, field).toLine();
        }

        // Before saving: if this fails nothing is in the file yet, so a retry can't save it twice
        String myName = users.findById(me).getFullName();
        ChatMessage saved = chats.append(ChatFiles.oneToOne(me, data.friendId), me, text);

        // Live to the friend if they are signed in; if not, they read it from the history later
        Map<String, Object> push = new LinkedHashMap<>();
        push.put("from", me);
        push.put("from_name", myName);
        push.put("text", saved.text);
        push.put("time", saved.time);
        client.pushTo(data.friendId, Message.push(Protocol.CHAT_MESSAGE, push));

        Map<String, Object> reply = new LinkedHashMap<>();
        reply.put("time", saved.time);
        return Message.ok(id, reply).toLine();
    }

    /** The text without spaces around it, or null when it is empty or longer than 500. */
    static String clean(String text) {
        if (text == null) {
            return null;
        }
        String clean = text.replace("\r\n", "\n").replace('\r', '\n').strip();
        return clean.isEmpty() || clean.length() > MAX_TEXT ? null : clean;
    }

    private boolean areFriends(int me, int other) throws Exception {
        return me != other && Protocol.RELATION_FRIEND.equals(friends.getFriendshipStatus(me, other));
    }

    private static ChatData dataOf(Message request) {
        try {
            return request.getData(ChatData.class);
        } catch (RuntimeException e) {
            return null; // friend_id that is not a number
        }
    }

    private static int idOf(Message request) {
        return request.getId() == null ? 0 : request.getId();
    }
}
