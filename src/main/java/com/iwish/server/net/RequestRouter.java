package com.iwish.server.net;

import com.iwish.server.util.ServerLog;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sends every request line to the handler registered for its type (Server core card, step 3 of 5).
 *
 * <p>Register once, at startup: {@code router.register("LOGIN", new AuthHandler());}. After that
 * one call to {@link #route(String, ClientHandler)} per line does everything: parse the envelope,
 * apply the session rule, dispatch, and turn every failure into a protocol error instead of a
 * broken connection.</p>
 */
public final class RequestRouter {

    /**
     * The only types accepted before a user has signed in: the two that create a session, plus
     * PING, which carries no data and keeps an idle connection alive on the login screen too.
     */
    private static final String LOGIN = "LOGIN";
    private static final String REGISTER = "REGISTER";
    private static final String PING = "PING";

    /** How many stack frames of a failed handler go into the log. */
    private static final int LOGGED_FRAMES = 8;

    private final Map<String, RequestHandler> handlers = new ConcurrentHashMap<>();

    /** Adds one type. Called once per type when the server starts. */
    public void register(String type, RequestHandler handler) {
        handlers.put(type, handler);
    }

    /** Answers one request line. Never throws: every failure becomes an error line. */
    public String route(String line, ClientHandler client) {
        Protocol.Message request;
        try {
            request = Protocol.parse(line);
        } catch (Protocol.ProtocolException e) {
            return Protocol.error(null, Protocol.BAD_REQUEST, e.getMessage());
        }

        // The session rule: who is asking is the userId stored on this connection after LOGIN.
        // A userId inside the request data is ignored, always.
        boolean signedIn = client.userId() != null;
        boolean allowedBeforeLogin = LOGIN.equals(request.type())
                || REGISTER.equals(request.type())
                || PING.equals(request.type());
        if (!signedIn && !allowedBeforeLogin) {
            return Protocol.error(request.id(), Protocol.NOT_SIGNED_IN, "sign in first");
        }

        RequestHandler handler = handlers.get(request.type());
        if (handler == null) {
            return Protocol.error(request.id(), Protocol.UNKNOWN_REQUEST,
                    "not implemented yet: " + request.type());
        }

        try {
            return handler.handle(request, client);
        } catch (Exception e) {
            logFailure(request.type(), e);
            return Protocol.error(request.id(), Protocol.SERVER_ERROR,
                    "the server could not answer " + request.type());
        }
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
