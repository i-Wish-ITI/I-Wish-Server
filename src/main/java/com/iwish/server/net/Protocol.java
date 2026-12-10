package com.iwish.server.net;

import com.iwish.server.util.Json;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The wire format of the i-Wish server (Server core card, step 3 of 5).
 *
 * <p>One JSON object per line, UTF-8, newline terminated, never pretty printed:</p>
 *
 * <pre>
 * request   {"type":"LOGIN","id":7,"data":{...}}
 * response  {"id":7,"status":"OK","data":{...}}
 * error     {"id":7,"status":"ERROR","code":"NOT_SIGNED_IN","message":"..."}
 * push      {"type":"NOTIFY","data":{...}}     (no id, sent by the server on its own)
 * </pre>
 *
 * <p>This class only reads and writes those lines. Who is allowed to ask what is the router's job.</p>
 */
public final class Protocol {

    // ---------- error codes ----------

    /** The line was not a valid envelope, or its fields have the wrong shape. */
    public static final String BAD_REQUEST = "BAD_REQUEST";
    /** The type is valid but no handler is registered for it (yet). The team doc's name. */
    public static final String UNKNOWN_REQUEST = "UNKNOWN_REQUEST";
    /** The request needs a signed-in user and this connection has none. */
    public static final String NOT_SIGNED_IN = "NOT_SIGNED_IN";
    /** A handler failed. The details are in the server log, not in the reply. */
    public static final String SERVER_ERROR = "SERVER_ERROR";
    /** LOGIN: the email and password do not match a user. The team doc's name. */
    public static final String BAD_CREDENTIALS = "BAD_CREDENTIALS";
    /** LOGIN: this user is already signed in on another connection (used from step 4). */
    public static final String ALREADY_ONLINE = "ALREADY_ONLINE";

    private Protocol() {
    }

    // ---------- the envelope ----------

    /** One decoded line: what is asked, which request it answers, and its payload. */
    public record Message(String type, Long id, Map<String, Object> data) {

        /** A payload value as text, or null when the key is absent. */
        public String text(String key) {
            Object value = data.get(key);
            return value == null ? null : String.valueOf(value);
        }
    }

    /** Thrown when a line cannot be read as a valid envelope. The router answers BAD_REQUEST. */
    public static class ProtocolException extends RuntimeException {

        public ProtocolException(String message) {
            super(message);
        }
    }

    /**
     * Reads one request line and checks the envelope: type is required and uppercase, id is
     * optional (a push has none), data defaults to an empty map and must be an object when present.
     */
    public static Message parse(String line) {
        Map<String, Object> envelope;
        try {
            envelope = Json.read(line);
        } catch (Json.JsonException e) {
            throw new ProtocolException("not a JSON object: " + e.getMessage());
        }

        Object type = envelope.get("type");
        if (!(type instanceof String) || ((String) type).isBlank()) {
            throw new ProtocolException("type is required");
        }
        String name = (String) type;
        if (!name.equals(name.toUpperCase())) {
            throw new ProtocolException("type must be uppercase: " + name);
        }

        Object rawId = envelope.get("id");
        Long id = null;
        if (rawId != null) {
            if (!(rawId instanceof Long)) {
                throw new ProtocolException("id must be a whole number");
            }
            id = (Long) rawId;
        }

        Object rawData = envelope.get("data");
        Map<String, Object> data;
        if (rawData == null) {
            data = new LinkedHashMap<>();
        } else if (rawData instanceof Map) {
            @SuppressWarnings("unchecked")
            Map<String, Object> object = (Map<String, Object>) rawData;
            data = object;
        } else {
            throw new ProtocolException("data must be a JSON object");
        }

        return new Message(name, id, data);
    }

    // ---------- the three answers ----------

    /** {@code {"id":7,"status":"OK","data":{...}}} */
    public static String ok(Long id, Map<String, Object> data) {
        Map<String, Object> reply = new LinkedHashMap<>();
        if (id != null) {
            reply.put("id", id);
        }
        reply.put("status", "OK");
        reply.put("data", data == null ? new LinkedHashMap<>() : data);
        return Json.write(reply);
    }

    /** {@code {"id":7,"status":"ERROR","code":"NOT_SIGNED_IN","message":"..."}} */
    public static String error(Long id, String code, String message) {
        Map<String, Object> reply = new LinkedHashMap<>();
        if (id != null) {
            reply.put("id", id);
        }
        reply.put("status", "ERROR");
        reply.put("code", code);
        reply.put("message", message);
        return Json.write(reply);
    }

    /** {@code {"type":"NOTIFY","data":{...}}} - the server speaking on its own, so no id. */
    public static String push(String type, Map<String, Object> data) {
        Map<String, Object> event = new LinkedHashMap<>();
        event.put("type", type);
        event.put("data", data == null ? new LinkedHashMap<>() : data);
        return Json.write(event);
    }

    // ---------- small helpers for handlers ----------

    /** Builds a payload map: {@code data("user_id", 3, "name", "Sara")}. */
    public static Map<String, Object> data(Object... keyValuePairs) {
        if (keyValuePairs.length % 2 != 0) {
            throw new IllegalArgumentException("data() needs an even number of arguments");
        }
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < keyValuePairs.length; i += 2) {
            map.put(String.valueOf(keyValuePairs[i]), keyValuePairs[i + 1]);
        }
        return map;
    }
}
