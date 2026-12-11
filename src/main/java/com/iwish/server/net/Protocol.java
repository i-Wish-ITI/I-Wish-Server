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
    public static final String GET_CHAT_HISTORY = "GET_CHAT_HISTORY";
    public static final String SEND_CHAT = "SEND_CHAT";
    public static final String JOIN_GIFT_CHAT = "JOIN_GIFT_CHAT";
    public static final String GET_GIFT_CHAT = "GET_GIFT_CHAT";
    public static final String SEND_GIFT_CHAT = "SEND_GIFT_CHAT";
    // keep alive
    public static final String PING = "PING";

    // TODO Ahmed: friends, catalog and wishes requests from PROTOCOL.md
    // (SEARCH_USERS ... REMOVE_FRIEND, GET_CATALOG ... GET_FRIEND_WISHES)

    // TODO Zahira: chip-in and notifications requests from PROTOCOL.md
    // (CONTRIBUTE, GET_COMPLETION, GET_NOTIFICATIONS, MARK_READ)

    // ---------- pushes (server to client, no id) ----------
    public static final String CHAT_MESSAGE = "CHAT_MESSAGE";
    public static final String GIFT_CHAT_MESSAGE = "GIFT_CHAT_MESSAGE";

    // TODO Ahmed: FRIENDS_CHANGED
    public static final String SERVER_STOPPING = "SERVER_STOPPING"; // the admin pressed Stop
    public static final String KICKED = "KICKED"; // the admin kicked this user
    // TODO Zahira: NOTIFY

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

    // TODO Ahmed: friends, catalog and wishes errors (NOT_FRIENDS is used by the chats too)
    // TODO Zahira: chip-in errors

    // TODO Ahmed: relation values for SEARCH_USERS and wish status values
    // TODO Zahira: notification types (same as the notifications table)
}
