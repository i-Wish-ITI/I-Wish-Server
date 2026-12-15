package com.iwish.server.net;

import java.time.LocalDateTime;
import java.util.List;

/**
 * What the admin window needs from the socket server (the "Server core" card).
 *
 * The real server implements this interface and installs itself with
 * ServerContext.install(new MyServer()) before the window opens. start() and stop() are
 * called on a background thread, so they may block. getConnectedClients() must return a snapshot
 * and be safe to call from any thread (the window reads it once per second).
 */
public interface ServerService {

    /** Opens the server socket. Throws if it cannot (for example when the port is already in use). */
    void start() throws Exception;

    /** Closes the server socket and drops every client. */
    void stop() throws Exception;

    boolean isRunning();

    /** The port clients connect to (5005 in the protocol). */
    int getPort();

    /** When start() succeeded, or null while stopped. */
    LocalDateTime getStartedAt();

    /** Snapshot of the clients that are signed in right now. */
    List<ClientInfo> getConnectedClients();

    /** Disconnects one client by username (the Kick button). */
    void kick(String username);

    /** Sends one push to that user's connection. False when they are not signed in. */
    boolean push(int userId, Message message);
}
