package com.iwish.server.net;

/**
 * Answers one request type (Server core card, step 3 of 5).
 *
 * <p>A handler gets the decoded request and the connection it came from, and returns a full
 * response line built with {@link Protocol}. It never writes to the socket itself: the router
 * sends what it returns, and turns any exception into SERVER_ERROR.</p>
 */
public interface RequestHandler {

    /** Returns the response line for this request. Throwing is allowed; the router handles it. */
    String handle(Protocol.Message request, ClientHandler client) throws Exception;
}
