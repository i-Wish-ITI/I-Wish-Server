package com.iwish.server.net;

import com.iwish.server.util.ServerLog;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sends every request line to the handler registered for its type (Server core card, step 3 of 5).
 *
 * <p>Register once, at startup: {@code router.register(Protocol.LOGIN, new AuthHandler());}. After
 * that one call to {@link #route(String, ClientHandler)} per line does everything: parse the
 * envelope, apply the session rule, dispatch, and turn handler failures into a protocol error
 * instead of a broken connection.</p>
 *
 * <p>Every request and its answer go to the server log (step 5), one line each, so the Log screen
 * and the terminal show what the server actually did.</p>
 */
public final class RequestRouter {

    /**
     * The only types accepted before a user has signed in: the two that create a session, plus
     * PING, which carries no data and keeps an idle connection alive on the login screen too.
     */
    private static final String LOGIN = Protocol.LOGIN;
    private static final String REGISTER = Protocol.REGISTER;
    private static final String PING = Protocol.PING;

    /** How many stack frames of a failed handler go into the log. */
    private static final int LOGGED_FRAMES = 8;

    private final Map<String, RequestHandler> handlers = new ConcurrentHashMap<>();

    /** Adds one type. Called once per type when the server starts. */
    public void register(String type, RequestHandler handler) {
        handlers.put(type, handler);
    }

    /** Answers one request line, or returns null when the line is unreadable and should be skipped. */
    public String route(String line, ClientHandler client) {
        Message request;
        try {
            request = Message.fromLine(line);
        } catch (RuntimeException e) {
            // Not JSON at all. Log it and skip: no reply, per the team agreement.
            ServerLog.warn("Bad line from " + client.remoteIp() + ", not JSON");
            return null;
        }

        int id = request.getId() == null ? 0 : request.getId();
        String type = request.getType() == null ? "" : request.getType();
        // PING comes every few seconds from every client, it would push the real lines out of the log
        boolean quiet = PING.equals(type);
        if (!quiet) {
            ServerLog.info("REQ " + type + " id " + id + " from " + who(client));
        }

        // The session rule: who is asking is the userId stored on this connection after LOGIN.
        // A userId inside the request data is ignored, always.
        boolean signedIn = client.userId() != null;
        boolean allowedBeforeLogin = LOGIN.equals(type)
                || REGISTER.equals(type)
                || PING.equals(type);
        if (!signedIn && !allowedBeforeLogin) {
            ServerLog.warn("REQ " + type + " id " + id + " refused: not signed in");
            return Message.error(id, Protocol.NOT_SIGNED_IN).toLine();
        }

        RequestHandler handler = handlers.get(type);
        if (handler == null) {
            ServerLog.warn("REQ " + type + " id " + id + " has no handler yet");
            return Message.error(id, Protocol.UNKNOWN_REQUEST).toLine();
        }

        try {
            String reply = handler.handle(request, client);
            if (!quiet) {
                ServerLog.info("REP " + type + " id " + id + " sent to " + who(client));
            }
            return reply;
        } catch (Exception e) {
            logFailure(type, e);
            return Message.error(id, Protocol.SERVER_ERROR).toLine();
        }
    }

    /** "username (ip)", or just the ip before sign in. */
    private static String who(ClientHandler client) {
        String username = client.username();
        return username == null ? client.remoteIp() : username + " (" + client.remoteIp() + ")";
    }

    /** One error line plus the first frames of the stack, because ServerLog only takes text. */
    private static void logFailure(String type, Exception e) {
        ServerLog.error("Request " + type + " failed: " + e);
        StackTraceElement[] frames = e.getStackTrace();
        int shown = Math.min(frames.length, LOGGED_FRAMES);
        for (int i = 0; i < shown; i++) {
            ServerLog.error("    at " + frames[i]);
        }
        if (frames.length > shown) {
            ServerLog.error("    ... " + (frames.length - shown) + " more frames");
        }
    }
}
