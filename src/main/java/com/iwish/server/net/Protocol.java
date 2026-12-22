package com.iwish.server.net;

import com.google.gson.FieldNamingPolicy;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonSerializer;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Names from docs/PROTOCOL.md. This file is the same in the client and the server
 * (only the package line is different), so if you change it, change it in both repos.
 */
public final class Protocol {

    private Protocol() {
    }

    public static final int PORT = 5005;
    public static final int PING_EVERY_MS = 10_000;   // client sends PING this often
    public static final int STALE_MS = 15_000;        // no PING for this long: a new LOGIN takes the session
    public static final int TIMEOUT_MS = 30_000;      // server drops a client it has not heard from

    // One Gson for everything: full_name in JSON is fullName in Java,
    // dates are written like "2001-05-03" and "2026-12-18T18:42:10"
    public static final Gson GSON = new GsonBuilder()
            .setFieldNamingPolicy(FieldNamingPolicy.LOWER_CASE_WITH_UNDERSCORES)
            .registerTypeAdapter(LocalDate.class,
                    (JsonSerializer<LocalDate>) (date, type, ctx) -> new JsonPrimitive(date.toString()))
            .registerTypeAdapter(LocalDate.class,
                    (JsonDeserializer<LocalDate>) (json, type, ctx) -> LocalDate.parse(json.getAsString()))
            .registerTypeAdapter(LocalDateTime.class,
                    (JsonSerializer<LocalDateTime>) (time, type, ctx) -> new JsonPrimitive(time.withNano(0).toString()))
            .registerTypeAdapter(LocalDateTime.class,
                    (JsonDeserializer<LocalDateTime>) (json, type, ctx) -> LocalDateTime.parse(json.getAsString()))
            .create();

    // ---------- reply status ----------
    public static final String OK = "OK";
    public static final String ERROR = "ERROR";

    // ---------- requests (client to server) ----------
    // account and home (Mazen)
    public static final String REGISTER = "REGISTER";
    public static final String LOGIN = "LOGIN";
    public static final String LOGOUT = "LOGOUT";
    public static final String GET_PROFILE = "GET_PROFILE";
    public static final String UPDATE_PROFILE = "UPDATE_PROFILE";
    public static final String CHANGE_PASSWORD = "CHANGE_PASSWORD";
    public static final String GET_HOME_SUMMARY = "GET_HOME_SUMMARY";
    // chats (Mazen)
    public static final String GET_CHATS = "GET_CHATS";
    public static final String GET_CHAT_HISTORY = "GET_CHAT_HISTORY";
    public static final String SEND_CHAT = "SEND_CHAT";
    public static final String JOIN_GIFT_CHAT = "JOIN_GIFT_CHAT";
    public static final String GET_GIFT_CHAT = "GET_GIFT_CHAT";
    public static final String SEND_GIFT_CHAT = "SEND_GIFT_CHAT";
    // keep alive
    public static final String PING = "PING";

    // friends (Ahmed)
    public static final String SEARCH_USERS = "SEARCH_USERS";
    public static final String SEND_FRIEND_REQUEST = "SEND_FRIEND_REQUEST";
    public static final String GET_REQUESTS = "GET_REQUESTS";
    public static final String ACCEPT_REQUEST = "ACCEPT_REQUEST";
    public static final String DECLINE_REQUEST = "DECLINE_REQUEST";
    public static final String CANCEL_REQUEST = "CANCEL_REQUEST";
    public static final String GET_FRIENDS = "GET_FRIENDS";
    public static final String REMOVE_FRIEND = "REMOVE_FRIEND";    

    // catalog (Ahmed)
    public static final String GET_CATALOG = "GET_CATALOG";
    public static final String GET_IMAGE = "GET_IMAGE";

    // wishes (Ahmed)
    public static final String ADD_WISH = "ADD_WISH";
    public static final String UPDATE_WISH = "UPDATE_WISH";
    public static final String DELETE_WISH = "DELETE_WISH";
    public static final String GET_MY_WISHES = "GET_MY_WISHES";
    public static final String GET_FRIEND_WISHES = "GET_FRIEND_WISHES";
    public static final String GET_FEED = "GET_FEED";

    // chip-in and notifications (Zahira)
    public static final String CONTRIBUTE = "CONTRIBUTE";
    public static final String GET_COMPLETION = "GET_COMPLETION";
    public static final String GET_NOTIFICATIONS = "GET_NOTIFICATIONS";
    public static final String MARK_READ = "MARK_READ";

    // ---------- pushes (server to client, no id) ----------
    public static final String CHAT_MESSAGE = "CHAT_MESSAGE";
    public static final String GIFT_CHAT_MESSAGE = "GIFT_CHAT_MESSAGE";

    // friends (Ahmed)
    public static final String FRIENDS_CHANGED = "FRIENDS_CHANGED";
    public static final String SERVER_STOPPING = "SERVER_STOPPING"; // the admin pressed Stop
    public static final String KICKED = "KICKED"; // the admin kicked this user
    public static final String NOTIFY = "NOTIFY";

    // ---------- error codes ----------
    // any request
    public static final String NOT_SIGNED_IN = "NOT_SIGNED_IN";
    public static final String UNKNOWN_REQUEST = "UNKNOWN_REQUEST";
    public static final String INVALID_DATA = "INVALID_DATA";
    public static final String SERVER_ERROR = "SERVER_ERROR"; // the server failed, not the client
    // account (Mazen)
    public static final String EMAIL_EXISTS = "EMAIL_EXISTS";
    public static final String BAD_CREDENTIALS = "BAD_CREDENTIALS";
    public static final String ALREADY_ONLINE = "ALREADY_ONLINE";
    public static final String WRONG_PASSWORD = "WRONG_PASSWORD";
    // gift chat (Mazen)
    public static final String NOT_MEMBER = "NOT_MEMBER";

    // friends (Ahmed)
    public static final String ALREADY_FRIENDS = "ALREADY_FRIENDS";
    public static final String ALREADY_PENDING = "ALREADY_PENDING";
    public static final String REQUEST_NOT_FOUND = "REQUEST_NOT_FOUND";
    public static final String NOT_FRIENDS = "NOT_FRIENDS";

    // catalog (Ahmed)
    public static final String NOT_FOUND = "NOT_FOUND";

    // wishes (Ahmed)
    public static final String DUPLICATE_ITEM = "DUPLICATE_ITEM";
    public static final String INVALID_PRICE = "INVALID_PRICE";
    public static final String NOT_OWNER = "NOT_OWNER";
    public static final String PRICE_BELOW_COLLECTED = "PRICE_BELOW_COLLECTED";
    public static final String HAS_CONTRIBUTIONS = "HAS_CONTRIBUTIONS";
    
    // chip-in (Zahira)
    public static final String AMOUNT_TOO_SMALL = "AMOUNT_TOO_SMALL";
    public static final String AMOUNT_TOO_BIG = "AMOUNT_TOO_BIG";
    public static final String ITEM_COMPLETE = "ITEM_COMPLETE";
    public static final String IS_OWNER = "IS_OWNER";
    public static final String NOT_FUNDED = "NOT_FUNDED";

    // user relations (Ahmed)
    public static final String RELATION_NONE = "NONE";
    public static final String RELATION_PENDING_SENT = "PENDING_SENT";
    public static final String RELATION_PENDING_RECEIVED = "PENDING_RECEIVED";
    public static final String RELATION_FRIEND = "FRIEND";
    
    // notification types (Zahira), same values as the notifications table CHECK
    public static final String FRIEND_REQUEST = "FRIEND_REQUEST";
    public static final String REQUEST_ACCEPTED = "REQUEST_ACCEPTED";
    public static final String PROGRESS = "PROGRESS";
    public static final String PRICE_CHANGED = "PRICE_CHANGED";
    public static final String GIFT_COMPLETE = "GIFT_COMPLETE";
    public static final String GIFT_READY = "GIFT_READY";
}
