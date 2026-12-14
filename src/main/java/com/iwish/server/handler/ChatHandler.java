package com.iwish.server.handler;

import com.iwish.server.db.ChatFiles;
import com.iwish.server.db.FriendDAO;
import com.iwish.server.db.UserDAO;
import com.iwish.server.model.ChatMessage;
import com.iwish.server.net.ClientHandler;
import com.iwish.server.net.Message;
import com.iwish.server.net.Protocol;
import com.iwish.server.net.RequestRouter;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * GET_CHAT_HISTORY and SEND_CHAT (PROTOCOL.md, chats, screen C12): the 1-to-1 chat between two
 * friends. The history comes from the chat file every time; the client keeps nothing.
 */
public class ChatHandler {

    static final int MAX_TEXT = 500;

    private final FriendDAO friends = new FriendDAO();
    private final UserDAO users = new UserDAO();
    private final ChatFiles chats = new ChatFiles();

    public void registerAll(RequestRouter router) {
        router.register(Protocol.GET_CHAT_HISTORY, this::getHistory);
        router.register(Protocol.SEND_CHAT, this::send);
    }

    static class ChatData {
        Integer friendId;
        String text;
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

        ChatMessage saved = chats.append(ChatFiles.oneToOne(me, data.friendId), me, text);

        // Live to the friend if they are signed in; if not, they read it from the history later
        Map<String, Object> push = new LinkedHashMap<>();
        push.put("from", me);
        push.put("from_name", users.findById(me).getFullName());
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
